package com.liftboard.common.web;

import java.util.Objects;
import java.util.UUID;

/**
 * The signed-in caller, taken from a verified access token. Add a parameter of this type to a
 * controller method to receive it; the id never comes from the request body or path.
 *
 * @param id the user's id (the token's subject)
 */
public record AuthenticatedUser(UUID id) {

    /** Checks that the id is present. */
    public AuthenticatedUser {
        Objects.requireNonNull(id, "id");
    }
}
