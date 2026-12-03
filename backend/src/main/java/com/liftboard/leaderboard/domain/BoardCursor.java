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
 * OFFSET; docs/PLAN.md section 6.4). Boards are ordered by score (the weight lifted, highest
 * first), then by reps (most first), then by when the lift was performed (earliest first), then by
 * user id (docs/adr/0020).
 *
 * <p>The cursor holds only public ranking data, so it is not signed: a tampered cursor can only
 * start the page somewhere else on the same public board.
 *
 * @param scoreKg the last row's score
 * @param reps the last row's reps; 0 on the total board, where reps do not break ties
 * @param achievedAt the last row's lift time, to the microsecond (the database's precision)
 * @param userId the last row's lifter
 */
public record BoardCursor(BigDecimal scoreKg, int reps, Instant achievedAt, UUID userId) {

    private static final String VERSION = "b2";

    /** Checks the values and drops precision the database does not keep. */
    public BoardCursor {
        Objects.requireNonNull(scoreKg, "scoreKg");
        Objects.requireNonNull(userId, "userId");
        if (reps < 0) {
            throw new IllegalArgumentException("reps must not be negative");
        }
        achievedAt = Objects.requireNonNull(achievedAt, "achievedAt").truncatedTo(ChronoUnit.MICROS);
    }

    /**
     * Writes the cursor as an opaque, URL-safe string.
     *
     * @return the encoded cursor
     */
    public String encode() {
        long micros = ChronoUnit.MICROS.between(Instant.EPOCH, achievedAt);
        String raw = VERSION + "|" + scoreKg.toPlainString() + "|" + reps + "|" + micros + "|" + userId;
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
            if (parts.length != 5 || !VERSION.equals(parts[0])) {
                throw new IllegalArgumentException("bad format");
            }
            BigDecimal score = new BigDecimal(parts[1]);
            if (score.signum() < 0 || score.scale() > 2 || score.precision() > 8) {
                throw new IllegalArgumentException("bad score");
            }
            int reps = Integer.parseInt(parts[2]);
            if (reps > 100) {
                throw new IllegalArgumentException("bad reps");
            }
            Instant achievedAt = Instant.EPOCH.plus(Long.parseLong(parts[3]), ChronoUnit.MICROS);
            return new BoardCursor(score, reps, achievedAt, UUID.fromString(parts[4]));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("cursor is not valid", e);
        }
    }
}
