package com.liftboard.system.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * A snapshot showing that the service is up and can reach its database.
 *
 * @param version the version of the running backend build
 * @param checkedAt when the check was made, in UTC
 */
public record SystemStatus(String version, Instant checkedAt) {

    /** Rejects missing values. */
    public SystemStatus {
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(checkedAt, "checkedAt");
    }
}
