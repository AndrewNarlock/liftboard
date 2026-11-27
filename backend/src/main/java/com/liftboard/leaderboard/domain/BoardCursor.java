package com.liftboard.leaderboard.domain;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;

/**
 * Where a board page ended, so the next page starts right after it (keyset pagination, never
 * OFFSET; docs/PLAN.md section 6.4). Boards are ordered by score (highest first), then by when the
 * lift was performed (earliest first), then by user id.
 *
 * <p>The cursor holds only public ranking data, so it is not signed: a tampered cursor can only
 * start the page somewhere else on the same public board.
 *
 * @param scoreKg the last row's score
 * @param achievedAt the last row's lift time, to the microsecond (the database's precision)
 * @param userId the last row's lifter
 */
public record BoardCursor(BigDecimal scoreKg, Instant achievedAt, UUID userId) {

    private static final String VERSION = "b1";

    /** Checks the values and drops precision the database does not keep. */
    public BoardCursor {
        Objects.requireNonNull(scoreKg, "scoreKg");
        Objects.requireNonNull(userId, "userId");
        achievedAt = Objects.requireNonNull(achievedAt, "achievedAt").truncatedTo(ChronoUnit.MICROS);
    }

    /**
     * Writes the cursor as an opaque, URL-safe string.
     *
     * @return the encoded cursor
     */
    public String encode() {
        long micros = ChronoUnit.MICROS.between(Instant.EPOCH, achievedAt);
        String raw = VERSION + "|" + scoreKg.toPlainString() + "|" + micros + "|" + userId;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Reads a cursor written by {@link #encode()}.
     *
     * @param encoded the string from the previous page
     * @return the cursor
     * @throws IllegalArgumentException if it is not a cursor this server wrote
     */
    public static BoardCursor decode(String encoded) {
        try {
            if (encoded == null || encoded.length() > 200) {
                throw new IllegalArgumentException("bad length");
            }
            String raw = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
            String[] parts = raw.split("\\|", -1);
            if (parts.length != 4 || !VERSION.equals(parts[0])) {
                throw new IllegalArgumentException("bad format");
            }
            BigDecimal score = new BigDecimal(parts[1]);
            if (score.signum() < 0 || score.scale() > 2 || score.precision() > 8) {
                throw new IllegalArgumentException("bad score");
            }
            Instant achievedAt = Instant.EPOCH.plus(Long.parseLong(parts[2]), ChronoUnit.MICROS);
            return new BoardCursor(score, achievedAt, UUID.fromString(parts[3]));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("cursor is not valid", e);
        }
    }
}
