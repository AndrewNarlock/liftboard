package com.liftboard.gyms.domain;

import com.liftboard.common.persistence.BaseEntity;
import com.liftboard.common.text.Text;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Optional;

/**
 * A gym on the map.
 *
 * <p>The table also has a {@code location} column that the database derives from latitude and
 * longitude; it is used only by spatial queries ({@code GymQueries}) and is not mapped here.
 */
@Entity
@Table(name = "gyms")
public class Gym extends BaseEntity {

    /** Longest accepted name. */
    public static final int MAX_NAME_LENGTH = 120;
    /** Longest accepted address. */
    public static final int MAX_ADDRESS_LENGTH = 300;

    @Enumerated(EnumType.STRING)
    @Column(name = "osm_type", updatable = false)
    private OsmElementType osmType;

    @Column(name = "osm_id", updatable = false)
    private Long osmId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "address")
    private String address;

    @Column(name = "latitude", nullable = false)
    private double latitude;

    @Column(name = "longitude", nullable = false)
    private double longitude;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, updatable = false)
    private GymSource source;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private GymStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    /**
     * For JPA only. Imported gyms are written by the import's upsert ({@code GymQueries}); gyms
     * from approved suggestions arrive with the moderation queue in Phase 5.
     */
    protected Gym() {
    }

    /** @return the gym's name */
    public String name() {
        return name;
    }

    /** @return the street address, if known */
    public Optional<String> address() {
        return Optional.ofNullable(address);
    }

    /** @return where the gym is */
    public GeoPoint position() {
        return new GeoPoint(latitude, longitude);
    }

    /** @return where the record came from */
    public GymSource source() {
        return source;
    }

    /** @return whether it is shown on the map */
    public GymStatus status() {
        return status;
    }

    /** @return the OpenStreetMap element type, for imported gyms */
    public Optional<OsmElementType> osmType() {
        return Optional.ofNullable(osmType);
    }

    /** @return the OpenStreetMap element id, for imported gyms */
    public Optional<Long> osmId() {
        return Optional.ofNullable(osmId);
    }

    /** @return when the record was created */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return when the record last changed */
    public Instant updatedAt() {
        return updatedAt;
    }

    /**
     * Checks a gym name.
     *
     * @param name the name
     * @return the name, trimmed, with control and invisible format characters removed
     * @throws IllegalArgumentException if nothing is left or it is too long
     */
    public static String checkName(String name) {
        String cleaned = Text.singleLine(name);
        if (cleaned == null || cleaned.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("name must be 1 to " + MAX_NAME_LENGTH + " characters");
        }
        return cleaned;
    }

    /**
     * Checks an address.
     *
     * @param address the address, or {@code null}
     * @return the address trimmed, or {@code null} if it was blank
     * @throws IllegalArgumentException if it is too long
     */
    public static String checkAddress(String address) {
        String cleaned = Text.singleLine(address);
        if (cleaned == null) {
            return null;
        }
        if (cleaned.length() > MAX_ADDRESS_LENGTH) {
            throw new IllegalArgumentException("address must be at most " + MAX_ADDRESS_LENGTH + " characters");
        }
        return cleaned;
    }
}
