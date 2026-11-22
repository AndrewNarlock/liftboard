package com.liftboard.config;

import com.liftboard.common.crypto.SecretKeys;
import java.security.SecureRandom;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Loads the server's secret keys from {@code liftboard.secrets.*}.
 *
 * <p>In production ({@code liftboard.secrets.required=true}) a missing or short key stops the
 * application. Elsewhere a missing key is replaced by a random one, with a warning.
 */
@Configuration(proxyBeanMethods = false)
public class SecretKeysConfig {

    private static final Logger log = LoggerFactory.getLogger(SecretKeysConfig.class);

    /**
     * Builds the keys.
     *
     * @param properties the application settings
     * @return the keys used to sign tokens and compute HMACs
     * @throws IllegalStateException if a required key is missing, not base64, or too short
     */
    @Bean
    public SecretKeys secretKeys(LiftboardProperties properties) {
        LiftboardProperties.Secrets secrets = properties.secrets();
        byte[] signingKey = load("liftboard.secrets.token-signing-key", secrets.tokenSigningKey(), secrets.required());
        byte[] hmacKey = load("liftboard.secrets.hmac-key", secrets.hmacKey(), secrets.required());
        return new SecretKeys(secrets.tokenSigningKeyId(), signingKey, hmacKey);
    }

    static byte[] load(String name, String base64, boolean required) {
        if (base64 == null || base64.isBlank()) {
            if (required) {
                throw new IllegalStateException(name + " is required. Generate one with: openssl rand -base64 32");
            }
            log.warn("{} is not set; using a random key until the next restart (development only)", name);
            byte[] random = new byte[SecretKeys.MIN_KEY_BYTES];
            new SecureRandom().nextBytes(random);
            return random;
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(base64.strip());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(name + " must be base64", e);
        }
        if (key.length < SecretKeys.MIN_KEY_BYTES) {
            throw new IllegalStateException(name + " must decode to at least " + SecretKeys.MIN_KEY_BYTES + " bytes");
        }
        return key;
    }
}
