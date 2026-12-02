package com.liftboard.common.web;

import java.util.Collection;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * What marks an access token as a staff token for the admin page (docs/adr/0016), shared by the
 * code that issues tokens and the security rules that check them.
 *
 * <p>A staff token carries {@code scope=admin} and the staff member's {@code role}. Admin endpoints
 * accept only staff tokens, and every other endpoint refuses them, so moderator access stays on the
 * admin page and an app token can never reach it.
 */
public final class StaffTokens {

    /** The claim holding the token's scope. */
    public static final String SCOPE_CLAIM = "scope";
    /** The scope value of a staff token. */
    public static final String STAFF_SCOPE = "admin";
    /** The claim holding the staff role ({@code MODERATOR} or {@code ADMIN}). */
    public static final String ROLE_CLAIM = "role";
    /** The authority every staff token gets. */
    public static final String STAFF_AUTHORITY = "SCOPE_" + STAFF_SCOPE;
    /** The authority an admin's staff token also gets. */
    public static final String ADMIN_AUTHORITY = "ROLE_ADMIN";
    /** The authority a moderator's (and an admin's) staff token gets. */
    public static final String MODERATOR_AUTHORITY = "ROLE_MODERATOR";

    private StaffTokens() {
    }

    /**
     * Returns whether a decoded token is a staff token.
     *
     * @param jwt the token
     * @return {@code true} if its scope is {@value #STAFF_SCOPE}
     */
    public static boolean isStaffToken(Jwt jwt) {
        Object scope = jwt.getClaims().get(SCOPE_CLAIM);
        if (scope instanceof String text) {
            return text.equals(STAFF_SCOPE);
        }
        return scope instanceof Collection<?> values && values.contains(STAFF_SCOPE);
    }
}
