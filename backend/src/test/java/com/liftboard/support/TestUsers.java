package com.liftboard.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.util.UUID;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Helpers for acting as a signed-in user in web-layer tests. */
public final class TestUsers {

    private TestUsers() {
    }

    /**
     * Makes a request run as the given user, as if it carried a valid access token.
     *
     * @param userId the user
     * @return a request post-processor for MockMvc
     */
    public static RequestPostProcessor as(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString()));
    }
}
