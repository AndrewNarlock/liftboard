package com.liftboard.gyms.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.gyms.domain.BoundingBox;
import com.liftboard.gyms.domain.GeoPoint;
import com.liftboard.gyms.domain.Gym;
import com.liftboard.gyms.domain.GymSearchText;
import com.liftboard.gyms.domain.GymSummary;
import com.liftboard.gyms.repository.GymQueries;
import com.liftboard.gyms.repository.GymRepository;
import com.liftboard.gyms.service.GymViews.GymArea;
import com.liftboard.gyms.service.GymViews.GymDetails;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finding gyms: what is in a map area, search by name or address, what is near a point, and one
 * gym's details. Read-only.
 */
@Service
@Transactional(readOnly = true)
public class GymMapService {

    private final GymQueries queries;
    private final GymRepository gyms;
    private final GymAreaCache areaCache;
    private final GymProperties properties;

    /**
     * Creates the service.
     *
     * @param queries spatial and text queries
     * @param gyms single-gym lookups
     * @param areaCache recent map answers
     * @param properties limits
     */
    public GymMapService(GymQueries queries, GymRepository gyms, GymAreaCache areaCache, GymProperties properties) {
        this.queries = queries;
        this.gyms = gyms;
        this.areaCache = areaCache;
        this.properties = properties;
    }

    /**
     * Returns the gyms in a map area.
     *
     * <p>The box is grown to a grid first (see {@link BoundingBox#snappedToGrid()}), so the answer
     * can be shared through the cache; it may include a few gyms just outside the screen.
     *
     * @param bbox {@code west,south,east,north} in degrees
     * @return up to the map limit of gyms, and whether there were more
     * @throws ApiException {@code VALIDATION_FAILED} if the box is not valid
     */
    public GymArea inArea(String bbox) {
        BoundingBox box = parse("bbox", () -> BoundingBox.parse(bbox));
        return areaCache.get(box.snappedToGrid(), this::loadArea);
    }

    /**
     * Searches gyms by name or address.
     *
     * @param text what the user typed
     * @param latitude rank nearer gyms first when given together with {@code longitude}
     * @param longitude see {@code latitude}
     * @return the best matches
     * @throws ApiException {@code VALIDATION_FAILED} if the text is too short or long, or only one
     *     of latitude and longitude is given
     */
    public List<GymSummary> search(String text, Double latitude, Double longitude) {
        GymSearchText searchText = parse("q", () -> GymSearchText.of(text));
        GeoPoint near = optionalPoint(latitude, longitude);
        return queries.search(searchText, near, properties.searchLimit());
    }

    /**
     * Returns gyms near a point, nearest first.
     *
     * @param latitude the point's latitude
     * @param longitude the point's longitude
     * @param radiusKm how far to look, from 1 to the configured maximum
     * @return the gyms with their distances
     * @throws ApiException {@code VALIDATION_FAILED} for an invalid point or radius
     */
    public List<GymSummary> near(double latitude, double longitude, double radiusKm) {
        GeoPoint center = point(latitude, longitude);
        if (!(radiusKm > 0 && radiusKm <= properties.nearbyMaxRadiusKm())) {
            throw invalid("radiusKm", "must be more than 0 and at most " + properties.nearbyMaxRadiusKm());
        }
        return queries.near(center, radiusKm * 1000, properties.nearbyLimit());
    }

    /**
     * Returns one gym, open or closed.
     *
     * @param id the gym
     * @return its details
     * @throws ApiException {@code NOT_FOUND} if there is no such gym
     */
    public GymDetails get(UUID id) {
        Gym gym = gyms.findById(id).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Gym not found."));
        return new GymDetails(gym.id(), gym.name(), gym.address().orElse(null), gym.position(), gym.status(),
                gym.source());
    }

    /**
     * Returns the names of several gyms in one query, open or closed, for lists that show where
     * something happened (lift history, records).
     *
     * @param ids the gyms
     * @return name by id; ids that do not exist are left out
     */
    public Map<UUID, String> names(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> names = new HashMap<>();
        for (Gym gym : gyms.findAllById(Set.copyOf(ids))) {
            names.put(gym.id(), gym.name());
        }
        return names;
    }

    private GymArea loadArea(BoundingBox snapped) {
        int limit = properties.mapLimit();
        List<GymSummary> found = queries.inBoxes(snapped.parts(), limit + 1);
        boolean truncated = found.size() > limit;
        return new GymArea(truncated ? found.subList(0, limit) : found, truncated);
    }

    private static GeoPoint optionalPoint(Double latitude, Double longitude) {
        if (latitude == null && longitude == null) {
            return null;
        }
        if (latitude == null || longitude == null) {
            throw invalid("latitude", "latitude and longitude must be given together");
        }
        return point(latitude, longitude);
    }

    private static GeoPoint point(double latitude, double longitude) {
        try {
            return new GeoPoint(latitude, longitude);
        } catch (IllegalArgumentException e) {
            throw invalid(e.getMessage().startsWith("longitude") ? "longitude" : "latitude", e.getMessage());
        }
    }

    private static <T> T parse(String field, Supplier<T> parser) {
        try {
            return parser.get();
        } catch (IllegalArgumentException e) {
            throw invalid(field, e.getMessage());
        }
    }

    private static ApiException invalid(String field, String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "The request was not accepted.",
                List.of(new FieldViolation(field, message)), null);
    }
}
