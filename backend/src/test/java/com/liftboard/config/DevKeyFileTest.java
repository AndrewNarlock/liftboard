package com.liftboard.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.liftboard.common.crypto.SecretKeys;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Development keys kept in a file survive restarts, so staff TOTP secrets encrypted with a derived
 * key stay readable locally; production never uses the file.
 */
class DevKeyFileTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    private static LiftboardProperties props(boolean required, String signing, String hmac, Path file) {
        return new LiftboardProperties(
                new LiftboardProperties.Cors(List.of()),
                new LiftboardProperties.Secrets(required, signing, "k1", hmac, file == null ? "" : file.toString()),
                new LiftboardProperties.Email(LiftboardProperties.Email.Mode.LOG, "LiftBoard <no-reply@example.com>",
                        "support@example.com"));
    }

    @Test
    void generatedKeysAreSavedAndReusedOnTheNextStart(@TempDir Path dir) {
        Path file = dir.resolve("nested").resolve("dev-keys.properties");
        SecretKeys first = new SecretKeysConfig().secretKeys(props(false, null, null, file));
        SecretKeys second = new SecretKeysConfig().secretKeys(props(false, null, null, file));

        assertThat(file).exists();
        assertThat(second.hmacKey()).isEqualTo(first.hmacKey());
        assertThat(second.tokenSigningKey()).isEqualTo(first.tokenSigningKey());
        assertThat(first.hmacKey()).hasSize(SecretKeys.MIN_KEY_BYTES).isNotEqualTo(first.tokenSigningKey());
    }

    @Test
    void aConfiguredKeyWinsOverTheFile(@TempDir Path dir) {
        Path file = dir.resolve("dev-keys.properties");
        SecretKeys keys = new SecretKeysConfig().secretKeys(props(false, KEY, null, file));
        assertThat(keys.tokenSigningKey()).isEqualTo(new byte[32]);
        assertThat(keys.hmacKey()).isEqualTo(SecretKeysConfig.devKeys(file).getProperty("liftboard.secrets.hmac-key")
                .transform(Base64.getDecoder()::decode));
    }

    @Test
    void anIncompleteFileIsCompletedAndKeepsWhatItHad(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("dev-keys.properties");
        Files.writeString(file, "liftboard.secrets.hmac-key=" + KEY + "\n");
        Properties keys = SecretKeysConfig.devKeys(file);
        assertThat(keys.getProperty("liftboard.secrets.hmac-key")).isEqualTo(KEY);
        assertThat(keys.getProperty("liftboard.secrets.token-signing-key")).isNotBlank();
        assertThat(Files.readString(file)).contains("token-signing-key");
    }

    @Test
    void productionIgnoresTheFileAndStillRequiresRealKeys(@TempDir Path dir) {
        Path file = dir.resolve("dev-keys.properties");
        assertThatThrownBy(() -> new SecretKeysConfig().secretKeys(props(true, null, null, file)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("required");
        assertThat(file).doesNotExist();
    }

    @Test
    void withoutAFileKeysAreNewOnEveryStart() {
        SecretKeys a = new SecretKeysConfig().secretKeys(props(false, null, null, null));
        SecretKeys b = new SecretKeysConfig().secretKeys(props(false, null, null, null));
        assertThat(a.hmacKey()).isNotEqualTo(b.hmacKey());
    }
}
