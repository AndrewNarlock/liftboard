package com.liftboard.common.pagination;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Where a page of a list ordered by (time, id) ended (keyset pagination; docs/PLAN.md section 6.4).
 * The next page starts right after this row, so page 500 costs the same as page 1.
 *
 * <p>Each list writes its own {@code kind} into the cursor, so a cursor from one list is refused by
 * another. It is not signed: it only moves the start of a list the caller is already allowed to
 * read, and every read checks that permission again (docs/adr/0013).
 *
 * @param kind which list wrote it: 1 to 8 lowercase letters or digits
 * @param time the last row's time, to the microsecond
 * @param id the last row's id
 */
public record KeysetCursor(String kind, Instant time, UUID id) {

    private static final Pattern KIND = Pattern.compile("[a-z0-9]{1,8}");
    private static final int MAX_ENCODED_LENGTH = 200;

    /** Checks the values and drops precision the database does not keep. */
    public KeysetCursor {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(id, "id");
        if (!KIND.matcher(kind).matches()) {
            throw new IllegalArgumentException("kind must be 1-8 lowercase letters or digits");
        }
        time = Objects.requireNonNull(time, "time").truncatedTo(ChronoUnit.MICROS);
    }

    /**
     * Writes the cursor as an opaque, URL-safe string.
     *
     * @return the encoded cursor
     */
    public String encode() {
        String raw = kind + "|" + ChronoUnit.MICROS.between(Instant.EPOCH, time) + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Reads a cursor written by {@link #encode()} for the same list.
     *
     * @param kind the list that is reading it
     * @param encoded the string from the previous page
     * @return the cursor
     * @throws IllegalArgumentException if it is not a cursor this server wrote for that list
     */
    public static KeysetCursor decode(String kind, String encoded) {
        try {
            if (encoded == null || encoded.length() > MAX_ENCODED_LENGTH) {
                throw new IllegalArgumentException("bad length");
            }
            String[] parts = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8).split("\\|", -1);
            if (parts.length != 3 || !parts[0].equals(kind)) {
                throw new IllegalArgumentException("bad format");
            }
            return new KeysetCursor(kind, Instant.EPOCH.plus(Long.parseLong(parts[1]), ChronoUnit.MICROS),
                    UUID.fromString(parts[2]));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("cursor is not valid", e);
        }
    }

    /**
     * Reads an optional cursor.
     *
     * @param kind the list that is reading it
     * @param encoded the string from the previous page, or {@code null} or blank for the first page
     * @return the cursor, or {@code null} for the first page
     * @throws IllegalArgumentException if it is present but not valid for that list
     */
    public static KeysetCursor decodeOptional(String kind, String encoded) {
        return encoded == null || encoded.isBlank() ? null : decode(kind, encoded);
    }
}
