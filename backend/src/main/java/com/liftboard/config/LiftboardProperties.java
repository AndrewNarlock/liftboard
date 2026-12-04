package com.liftboard.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import com.liftboard.common.email.SupportContact;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * LiftBoard's application-wide settings, read from {@code liftboard.*} in the configuration.
 * Feature settings live with their feature (for example {@code AuthProperties}).
 *
 * <p>Values are validated at startup, so a bad setting stops the application immediately instead
 * of causing a failure later.
 *
 * @param cors which browser origins may call the API
 * @param secrets the server's secret keys
 * @param email how email is delivered
 */
@ConfigurationProperties("liftboard")
@Validated
public record LiftboardProperties(
        @Valid @NotNull @DefaultValue Cors cors,
        @Valid @NotNull @DefaultValue Secrets secrets,
        @Valid @NotNull @DefaultValue Email email) {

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

    /**
     * Secret keys, each base64-encoded and at least 32 bytes. Generate one with
     * {@code openssl rand -base64 32}.
     *
     * @param required {@code true} in production: the API refuses to start without real keys.
     *     Otherwise missing keys are replaced by random ones at startup (fine for development: you
     *     stay signed in through refresh tokens, which live in the database)
     * @param tokenSigningKey signs access tokens
     * @param tokenSigningKeyId names the signing key inside each token, for rotation
     * @param hmacKey protects codes, IP addresses in the audit log, local media URLs, and (through a
     *     derived key) staff TOTP secrets
     * @param devKeyFile development only: a file outside the repo where generated keys are kept, so
     *     they survive restarts (encrypted staff TOTP secrets need the same key every time). Empty:
     *     new random keys on every start. Ignored when {@code required} is true
     */
    public record Secrets(
            @DefaultValue("false") boolean required,
            String tokenSigningKey,
            @NotBlank @DefaultValue("k1") String tokenSigningKeyId,
            String hmacKey,
            @DefaultValue("") String devKeyFile) {

        /** Hides the keys from logs and error messages. */
        @Override
        public String toString() {
            return "Secrets[required=" + required + ", tokenSigningKeyId=" + tokenSigningKeyId + ", keys=<hidden>]";
        }
    }

    /**
     * Email delivery.
     *
     * @param mode {@code log} writes emails to the log (local development and tests only);
     *     {@code smtp} sends them through the server in {@code spring.mail.*}
     * @param from the sender shown to recipients
     * @param support the address people write to for help or to appeal a ban (emails come from a
     *     no-reply sender). Production refuses the {@code .invalid} default
     */
    public record Email(
            @NotNull @DefaultValue("log") Mode mode,
            @NotBlank @DefaultValue("LiftBoard <no-reply@liftboard.invalid>") String from,
            @NotBlank @jakarta.validation.constraints.Email @DefaultValue(SupportContact.PLACEHOLDER) String support) {

        /** How email is delivered. */
        public enum Mode {
            /** Write to the log. Refused in production. */
            LOG,
            /** Send over SMTP. */
            SMTP
        }
    }
}
