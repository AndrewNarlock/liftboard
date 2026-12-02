package com.liftboard.config;

import com.liftboard.common.crypto.SecretKeys;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Properties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Loads the server's secret keys from {@code liftboard.secrets.*}.
 *
 * <p>In production ({@code liftboard.secrets.required=true}) a missing or short key stops the
 * application. Elsewhere a missing key is replaced by a generated one, with a warning. With
 * {@code liftboard.secrets.dev-key-file} set (the {@code local} profile sets it to a file in the
 * user's home folder), generated keys are saved there and reused on the next start, so data
 * encrypted with a derived key, such as staff TOTP secrets, stays readable. Without it they are new
 * on every start (tests).
 */
@Configuration(proxyBeanMethods = false)
public class SecretKeysConfig {

    private static final Logger log = LoggerFactory.getLogger(SecretKeysConfig.class);
    private static final String SIGNING = "liftboard.secrets.token-signing-key";
    private static final String HMAC = "liftboard.secrets.hmac-key";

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
        boolean required = secrets.required();
        boolean missing = isBlank(secrets.tokenSigningKey()) || isBlank(secrets.hmacKey());
        Properties devKeys = !required && missing && !isBlank(secrets.devKeyFile())
                ? devKeys(Path.of(secrets.devKeyFile()))
                : null;
        byte[] signingKey = load(SIGNING, orDev(secrets.tokenSigningKey(), devKeys, SIGNING), required);
        byte[] hmacKey = load(HMAC, orDev(secrets.hmacKey(), devKeys, HMAC), required);
        return new SecretKeys(secrets.tokenSigningKeyId(), signingKey, hmacKey);
    }

    static byte[] load(String name, String base64, boolean required) {
        if (isBlank(base64)) {
            if (required) {
                throw new IllegalStateException(name + " is required. Generate one with: openssl rand -base64 32");
            }
            log.warn("{} is not set; using a random key until the next restart (development only)", name);
            return randomKey();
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

    /**
     * Reads the development keys from a file, creating it with new random keys if it is missing or
     * incomplete. The file holds throwaway local keys only; it never goes near production.
     *
     * @param file where the keys live
     * @return the keys, by setting name
     * @throws UncheckedIOException if the file cannot be read or written
     */
    static Properties devKeys(Path file) {
        Properties keys = new Properties();
        try {
            if (Files.exists(file)) {
                try (InputStream in = Files.newInputStream(file)) {
                    keys.load(in);
                }
            }
            boolean changed = false;
            for (String name : new String[] {SIGNING, HMAC}) {
                if (isBlank(keys.getProperty(name))) {
                    keys.setProperty(name, Base64.getEncoder().encodeToString(randomKey()));
                    changed = true;
                }
            }
            if (changed) {
                Path parent = file.toAbsolutePath().getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                try (OutputStream out = Files.newOutputStream(file)) {
                    keys.store(out, "LiftBoard development keys (local only, never use in production)");
                }
                restrictToOwner(file);
                log.warn("Generated development keys in {}; they are reused on every local start", file);
            } else {
                log.info("Using development keys from {} (local only)", file);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read or write the development key file " + file, e);
        }
        return keys;
    }

    private static String orDev(String configured, Properties devKeys, String name) {
        return isBlank(configured) && devKeys != null ? devKeys.getProperty(name) : configured;
    }

    private static void restrictToOwner(Path file) {
        // Best effort: works on Linux and macOS; Windows keeps the user folder private already.
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException e) {
            log.debug("Could not restrict permissions on {}", file);
        }
    }

    private static byte[] randomKey() {
        byte[] random = new byte[SecretKeys.MIN_KEY_BYTES];
        new SecureRandom().nextBytes(random);
        return random;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
