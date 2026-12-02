package com.liftboard.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.liftboard.common.crypto.SecretKeys;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** TOTP secrets are stored encrypted and cannot be read or changed without the server key. */
class TotpCipherTest {

    private static SecretKeys keys(byte fill) {
        byte[] signing = new byte[32];
        byte[] hmac = new byte[32];
        Arrays.fill(signing, (byte) 1);
        Arrays.fill(hmac, fill);
        return new SecretKeys("k1", signing, hmac);
    }

    @Test
    void roundTrips() {
        TotpCipher cipher = new TotpCipher(keys((byte) 7));
        byte[] secret = "12345678901234567890".getBytes();
        byte[] stored = cipher.encrypt(secret);
        assertThat(stored).hasSize(12 + secret.length + 16).isNotEqualTo(secret);
        assertThat(cipher.decrypt(stored)).isEqualTo(secret);
    }

    @Test
    void encryptsTheSameSecretDifferentlyEachTime() {
        TotpCipher cipher = new TotpCipher(keys((byte) 7));
        byte[] secret = new byte[20];
        assertThat(cipher.encrypt(secret)).isNotEqualTo(cipher.encrypt(secret));
    }

    @Test
    void refusesAnotherKeyOrAChangedValue() {
        byte[] stored = new TotpCipher(keys((byte) 7)).encrypt(new byte[20]);
        assertThatThrownBy(() -> new TotpCipher(keys((byte) 8)).decrypt(stored)).isInstanceOf(IllegalStateException.class);
        byte[] tampered = stored.clone();
        tampered[tampered.length - 1] ^= 1;
        assertThatThrownBy(() -> new TotpCipher(keys((byte) 7)).decrypt(tampered))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new TotpCipher(keys((byte) 7)).decrypt(new byte[5]))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new TotpCipher(keys((byte) 7)).decrypt(null)).isInstanceOf(IllegalStateException.class);
    }
}
