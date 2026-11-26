package com.liftboard.gyms.repository;

import com.liftboard.gyms.domain.BoundingBox;
import com.liftboard.gyms.domain.GeoPoint;
import com.liftboard.gyms.domain.GymSearchText;
import com.liftboard.gyms.domain.GymSummary;
import com.liftboard.gyms.domain.OsmElementType;
import com.liftboard.gyms.domain.OsmGym;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The spatial and text queries behind the map, plus the import's upsert. Plain SQL, because they
 * rely on PostGIS and pg_trgm operators that JPA does not know.
 *
 * <p>Every read filters on {@code status = 'ACTIVE'} written as a literal, which is what lets
 * PostgreSQL use the partial indexes from V3.
 */
@Repository
public class GymQueries {

    private static final String SUMMARY_COLUMNS = "id, name, address, latitude, longitude";
    private static final String POINT = "ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography";

    private final JdbcClient jdbc;

    /**
     * Creates the queries.
     *
     * @param jdbc the database client
     */
    public GymQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Returns active gyms inside one or more boxes that do not cross the antimeridian.
     *
     * <p>Uses the planar bounding-box operator {@code &&} on the {@code gyms_active_box} GiST index,
     * so the cost grows with the number of results, not the size of the table.
     *
     * @param boxes one or two boxes (see {@link BoundingBox#parts()})
     * @param limit the most rows to return
     * @return the gyms, in a stable order
     */
    public List<GymSummary> inBoxes(List<BoundingBox> boxes, int limit) {
        if (boxes.isEmpty()) {
            return List.of();
        }
        if (boxes.stream().anyMatch(BoundingBox::crossesAntimeridian)) {
            throw new IllegalArgumentException("split boxes that cross the antimeridian first");
        }
        List<String> conditions = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) {
            conditions.add("location::geometry && ST_MakeEnvelope(:w" + i + ", :s" + i + ", :e" + i + ", :n" + i
                    + ", 4326)");
        }
        String sql = "SELECT " + SUMMARY_COLUMNS + ", NULL::float8 AS distance_m FROM gyms"
                + " WHERE status = 'ACTIVE' AND (" + String.join(" OR ", conditions) + ") ORDER BY id LIMIT :limit";
        JdbcClient.StatementSpec statement = jdbc.sql(sql).param("limit", limit);
        for (int i = 0; i < boxes.size(); i++) {
            BoundingBox box = boxes.get(i);
            statement = statement.param("w" + i, box.west()).param("s" + i, box.south())
                    .param("e" + i, box.east()).param("n" + i, box.north());
        }
        return statement.query(SUMMARY).list();
    }

    /**
     * Finds active gyms whose name or address contains the text, or whose name is close to it
     * (trigram word similarity, so small typos still match).
     *
     * <p>Order: names that start with the text, then the closest names, then the nearest to
     * {@code near} when given.
     *
     * @param text the cleaned search text
     * @param near rank nearer gyms first among equal matches, and report distances; may be {@code null}
     * @param limit the most rows to return
     * @return the matches
     */
    public List<GymSummary> search(GymSearchText text, GeoPoint near, int limit) {
        String distance = near == null ? "NULL::float8" : "ST_Distance(location, " + POINT + ")";
        String sql = "SELECT " + SUMMARY_COLUMNS + ", " + distance + " AS distance_m FROM gyms"
                + " WHERE status = 'ACTIVE'"
                + " AND (name ILIKE :contains ESCAPE '\\' OR address ILIKE :contains ESCAPE '\\' OR :text <% name)"
                + " ORDER BY (name ILIKE :prefix ESCAPE '\\') DESC, word_similarity(:text, name) DESC,"
                + " distance_m NULLS LAST, id LIMIT :limit";
        JdbcClient.StatementSpec statement = jdbc.sql(sql)
                .param("contains", text.containsPattern())
                .param("prefix", text.prefixPattern())
                .param("text", text.lowercase())
                .param("limit", limit);
        if (near != null) {
            statement = statement.param("lat", near.latitude()).param("lon", near.longitude());
        }
        return statement.query(SUMMARY).list();
    }

    /**
     * Returns active gyms within a radius, nearest first, using the {@code gyms_active_location}
     * index ({@code ST_DWithin} on the geography, so distances are true metres).
     *
     * @param center the point to search around
     * @param radiusMeters how far to look
     * @param limit the most rows to return
     * @return the gyms with their distances
     */
    public List<GymSummary> near(GeoPoint center, double radiusMeters, int limit) {
        String sql = "SELECT " + SUMMARY_COLUMNS + ", ST_Distance(location, " + POINT + ") AS distance_m"
                + " FROM gyms WHERE status = 'ACTIVE' AND ST_DWithin(location, " + POINT + ", :radius)"
                + " ORDER BY distance_m, id LIMIT :limit";
        return jdbc.sql(sql)
                .param("lat", center.latitude())
                .param("lon", center.longitude())
                .param("radius", radiusMeters)
                .param("limit", limit)
                .query(SUMMARY)
                .list();
    }

    /**
     * Inserts an imported gym, or updates the row with the same OSM reference if its name,
     * address or position changed. The status is never touched, so a gym a moderator closed stays
     * closed.
     *
     * @param gym the imported gym
     * @param newId the id to use if the gym is new
     * @param now the current time
     * @return what happened to the row
     */
    public UpsertOutcome upsertOsm(OsmGym gym, UUID newId, Instant now) {
        String sql = """
                INSERT INTO gyms (id, osm_type, osm_id, name, address, latitude, longitude, source, status,
                                  created_at, updated_at)
                VALUES (:id, :type, :osmId, :name, :address, :lat, :lon, 'OSM', 'ACTIVE', :now, :now)
                ON CONFLICT (osm_type, osm_id) DO UPDATE
                    SET name = EXCLUDED.name, address = EXCLUDED.address,
                        latitude = EXCLUDED.latitude, longitude = EXCLUDED.longitude,
                        updated_at = EXCLUDED.updated_at, version = gyms.version + 1
                    WHERE (gyms.name, gyms.address, gyms.latitude, gyms.longitude)
                          IS DISTINCT FROM (EXCLUDED.name, EXCLUDED.address, EXCLUDED.latitude, EXCLUDED.longitude)
                RETURNING (xmax = 0) AS inserted
                """;
        return jdbc.sql(sql)
                .param("id", newId)
                .param("type", gym.type().name())
                .param("osmId", gym.osmId())
                .param("name", gym.name())
                .param("address", gym.address())
                .param("lat", gym.position().latitude())
                .param("lon", gym.position().longitude())
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .query(Boolean.class)
                .optional()
                .map(inserted -> inserted ? UpsertOutcome.INSERTED : UpsertOutcome.UPDATED)
                .orElse(UpsertOutcome.UNCHANGED);
    }

    /**
     * Hides an imported gym that the import rules now reject (for example a yoga studio that was
     * imported before the rules learned to skip it). Does nothing if there is no such active gym.
     *
     * @param type the OSM element type
     * @param osmId the OSM id
     * @param now the current time
     * @return {@code true} if a gym was hidden
     */
    public boolean hideOsm(OsmElementType type, long osmId, Instant now) {
        return jdbc.sql("""
                UPDATE gyms SET status = 'CLOSED', updated_at = :now, version = version + 1
                WHERE osm_type = :type AND osm_id = :osmId AND source = 'OSM' AND status = 'ACTIVE'
                """)
                .param("type", type.name())
                .param("osmId", osmId)
                .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .update() > 0;
    }

    /** What an upsert did. */
    public enum UpsertOutcome {
        /** A new gym was added. */
        INSERTED,
        /** An existing gym's details changed. */
        UPDATED,
        /** The gym was already up to date. */
        UNCHANGED
    }

    private static final RowMapper<GymSummary> SUMMARY = GymQueries::mapSummary;

    private static GymSummary mapSummary(ResultSet rs, int row) throws SQLException {
        double distance = rs.getDouble("distance_m");
        Double distanceMeters = rs.wasNull() ? null : distance;
        return new GymSummary(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("address"),
                new GeoPoint(rs.getDouble("latitude"), rs.getDouble("longitude")), distanceMeters);
    }
}
