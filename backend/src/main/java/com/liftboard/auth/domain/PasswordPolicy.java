package com.liftboard.auth.domain;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Password rules from NIST SP 800-63B and docs/PLAN.md section 7: at least 10 characters, at most
 * 128 (long enough for passphrases, short enough that hashing stays cheap), not a well-known
 * password, and not the user's own email or username. No rules about digits or symbols; length
 * matters more and composition rules push people towards predictable patterns.
 */
public final class PasswordPolicy {

    /** Shortest accepted password. */
    public static final int MIN_LENGTH = 10;
    /** Longest accepted password. */
    public static final int MAX_LENGTH = 128;

    private static final String COMMON_PASSWORDS = "/auth/common-passwords.txt";
    private static final Set<String> COMMON = load();

    private PasswordPolicy() {
    }

    /**
     * Checks a new password.
     *
     * @param password the password
     * @param email the account's email, may be {@code null}
     * @param username the account's username, may be {@code null}
     * @return why it is not accepted, or empty if it is
     */
    public static Optional<String> problemWith(String password, String email, String username) {
        if (password == null) {
            return Optional.of("is required");
        }
        int length = password.codePointCount(0, password.length());
        if (length < MIN_LENGTH) {
            return Optional.of("must be at least " + MIN_LENGTH + " characters");
        }
        if (length > MAX_LENGTH) {
            return Optional.of("must be at most " + MAX_LENGTH + " characters");
        }
        String lower = password.toLowerCase(Locale.ROOT);
        if (COMMON.contains(lower)) {
            return Optional.of("is too common; choose something harder to guess");
        }
        if (matches(lower, email) || matches(lower, username)) {
            return Optional.of("must not be your email or username");
        }
        return Optional.empty();
    }

    /**
     * Returns how many common passwords are loaded. For tests.
     *
     * @return the list size
     */
    static int commonPasswordCount() {
        return COMMON.size();
    }

    private static boolean matches(String lowerPassword, String other) {
        return other != null && !other.isBlank() && lowerPassword.equals(other.strip().toLowerCase(Locale.ROOT));
    }

    private static Set<String> load() {
        try (InputStream in = PasswordPolicy.class.getResourceAsStream(COMMON_PASSWORDS)) {
            if (in == null) {
                throw new IllegalStateException(COMMON_PASSWORDS + " is missing from the classpath");
            }
            Set<String> passwords = new HashSet<>();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.strip();
                    if (!trimmed.isEmpty()) {
                        passwords.add(trimmed.toLowerCase(Locale.ROOT));
                    }
                }
            }
            return Set.copyOf(passwords);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
