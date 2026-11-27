package com.liftboard.lifts.domain;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;

/**
 * Where a page of lift history ended (keyset pagination, newest first; docs/PLAN.md section 6.4).
 * Not signed: it only moves the start of a list the caller may already read.
 *
 * @param performedAt the last row's lift time, to the microsecond
 * @param id the last row's id
 */
public record LiftCursor(Instant performedAt, UUID id) {

    private static final String VERSION = "l1";

    /** Checks the values and drops precision the database does not keep. */
    public LiftCursor {
        Objects.requireNonNull(id, "id");
        performedAt = Objects.requireNonNull(performedAt, "performedAt").truncatedTo(ChronoUnit.MICROS);
    }

    /**
     * Writes the cursor as an opaque, URL-safe string.
     *
     * @return the encoded cursor
     */
    public String encode() {
        String raw = VERSION + "|" + ChronoUnit.MICROS.between(Instant.EPOCH, performedAt) + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Reads a cursor written by {@link #encode()}.
     *
     * @param encoded the string from the previous page
     * @return the cursor
     * @throws IllegalArgumentException if it is not a cursor this server wrote
     */
    public static LiftCursor decode(String encoded) {
        try {
            if (encoded == null || encoded.length() > 200) {
                throw new IllegalArgumentException("bad length");
            }
            String[] parts = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8).split("\\|", -1);
            if (parts.length != 3 || !VERSION.equals(parts[0])) {
                throw new IllegalArgumentException("bad format");
            }
            return new LiftCursor(Instant.EPOCH.plus(Long.parseLong(parts[1]), ChronoUnit.MICROS),
                    UUID.fromString(parts[2]));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("cursor is not valid", e);
        }
    }
}
