package com.liftboard.users.domain;

import com.liftboard.common.text.ContentFilter;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Rules for usernames: 3 to 20 letters, digits or underscores, unique ignoring case, and not one of
 * a few reserved names that could be used to impersonate the service, and free of slurs
 * ({@link ContentFilter}).
 */
public final class UsernamePolicy {

    /** Allowed characters and length. */
    public static final Pattern FORMAT = Pattern.compile("^[A-Za-z0-9_]{3,20}$");

    /** Usernames given to deleted accounts start with this, so no one can register one. */
    public static final String DELETED_PREFIX = "deleted_";

    private static final Set<String> RESERVED = Set.of(
            "admin", "administrator", "root", "system", "support", "help", "liftboard", "official",
            "moderator", "mod", "staff", "team", "security", "me", "null", "undefined", "api", "app",
            // Words used in /users/... paths, so a username can never shadow an endpoint.
            "search", "suggestions");

    private UsernamePolicy() {
    }

    /**
     * Checks a username someone wants to register.
     *
     * @param username the requested name
     * @return why it is not allowed, or empty if it is allowed (uniqueness is checked separately)
     */
    public static Optional<String> problemWith(String username) {
        if (username == null || !FORMAT.matcher(username).matches()) {
            return Optional.of("must be 3-20 letters, digits or underscores");
        }
        String lower = username.toLowerCase(Locale.ROOT);
        if (RESERVED.contains(lower) || lower.startsWith(DELETED_PREFIX)
                || ContentFilter.standard().blocksUsername(username)) {
            return Optional.of("is not available");
        }
        return Optional.empty();
    }
}
