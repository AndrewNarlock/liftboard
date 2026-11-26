package com.liftboard.gyms.domain;

import java.util.Locale;

/**
 * What a user typed into gym search, cleaned up: trimmed, inner spaces collapsed, 2 to 100
 * characters.
 *
 * @param value the cleaned text
 */
public record GymSearchText(String value) {

    /** Shortest accepted search. One letter matches too much to be useful. */
    public static final int MIN_LENGTH = 2;
    /** Longest accepted search. */
    public static final int MAX_LENGTH = 100;

    /** Checks the length. */
    public GymSearchText {
        if (value == null || value.length() < MIN_LENGTH || value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("must be " + MIN_LENGTH + " to " + MAX_LENGTH + " characters");
        }
    }

    /**
     * Cleans up raw input.
     *
     * @param raw what the user typed
     * @return the cleaned search text
     * @throws IllegalArgumentException if it is too short or too long once cleaned
     */
    public static GymSearchText of(String raw) {
        String cleaned = raw == null ? "" : raw.strip().replaceAll("\\s+", " ");
        return new GymSearchText(cleaned);
    }

    /**
     * Returns a pattern for SQL {@code ILIKE ... ESCAPE '\'} that matches the text anywhere.
     * The user's own {@code %}, {@code _} and {@code \} are escaped, so they match literally.
     *
     * @return for example {@code %iron\_temple%}
     */
    public String containsPattern() {
        return "%" + escaped() + "%";
    }

    /**
     * Returns a pattern that matches names starting with the text, used to rank those first.
     *
     * @return for example {@code iron%}
     */
    public String prefixPattern() {
        return escaped() + "%";
    }

    /** @return the text in lowercase, for similarity scoring */
    public String lowercase() {
        return value.toLowerCase(Locale.ROOT);
    }

    private String escaped() {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
