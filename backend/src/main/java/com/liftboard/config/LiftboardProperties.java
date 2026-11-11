package com.liftboard.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * LiftBoard's own settings, read from {@code liftboard.*} in the configuration.
 *
 * <p>Values are validated at startup, so a bad setting stops the application immediately instead
 * of causing a failure later.
 *
 * @param cors which browser origins may call the API
 */
@ConfigurationProperties("liftboard")
@Validated
public record LiftboardProperties(@Valid @NotNull @DefaultValue Cors cors) {

    /**
     * Cross-origin settings. The mobile app does not need CORS; this exists for the moderator web
     * page, which runs in a browser.
     *
     * @param allowedOrigins exact origins such as {@code https://admin.example.com}; empty means
     *     no browser origin is allowed. Wildcards are rejected on purpose.
     */
    public record Cors(
            @NotNull @DefaultValue
            List<@Pattern(regexp = "https?://[A-Za-z0-9.-]+(:\\d{1,5})?",
                    message = "must be an exact origin such as https://admin.example.com") String> allowedOrigins) {

        /** Makes the list unmodifiable. */
        public Cors {
            allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
        }
    }
}
