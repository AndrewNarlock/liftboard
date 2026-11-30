package com.liftboard.common.pagination;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Keyset cursors: round trips, precision, and refusing anything this server did not write. */
class KeysetCursorTest {

    private static final UUID ID = UUID.fromString("0190f3a4-5b6c-7d8e-9f00-112233445566");

    @Test
    void roundTripsToTheMicrosecond() {
        Instant time = Instant.parse("2026-11-27T10:15:30.123456789Z");
        KeysetCursor cursor = new KeysetCursor("ff", time, ID);

        KeysetCursor read = KeysetCursor.decode("ff", cursor.encode());

        assertThat(read.time()).isEqualTo(Instant.parse("2026-11-27T10:15:30.123456Z"));
        assertThat(read.id()).isEqualTo(ID);
        assertThat(read).isEqualTo(cursor);
    }

    @Test
    void isUrlSafe() {
        String encoded = new KeysetCursor("cm", Instant.parse("2026-01-01T00:00:00Z"), ID).encode();
        assertThat(encoded).matches("[A-Za-z0-9_-]+");
    }

    @Test
    void aCursorFromOneListIsRefusedByAnother() {
        String following = new KeysetCursor("ff", Instant.now(), ID).encode();
        assertThatThrownBy(() -> KeysetCursor.decode("fn", following)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-base64!", "Zm9v", "ZmZ8MTIzfG5vdC1hLXV1aWQ", "ZmZ8eHh4fDAxOTBmM2E0LTViNmMtN2Q4ZS05ZjAwLTExMjIzMzQ0NTU2Ng"})
    void refusesGarbage(String encoded) {
        assertThatThrownBy(() -> KeysetCursor.decode("ff", encoded)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesExtraParts() {
        String raw = "ff|1|" + ID + "|extra";
        String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> KeysetCursor.decode("ff", encoded)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesOverlongInput() {
        assertThatThrownBy(() -> KeysetCursor.decode("ff", "a".repeat(201))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> KeysetCursor.decode("ff", null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anAbsentCursorMeansTheFirstPage() {
        assertThat(KeysetCursor.decodeOptional("ff", null)).isNull();
        assertThat(KeysetCursor.decodeOptional("ff", "  ")).isNull();
        String encoded = new KeysetCursor("ff", Instant.parse("2026-01-01T00:00:00Z"), ID).encode();
        assertThat(KeysetCursor.decodeOptional("ff", encoded)).isNotNull();
    }

    @Test
    void checksTheKind() {
        assertThatThrownBy(() -> new KeysetCursor("FF", Instant.now(), ID)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new KeysetCursor("a|b", Instant.now(), ID)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new KeysetCursor("toolongkind", Instant.now(), ID))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new KeysetCursor("ff", null, ID)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new KeysetCursor("ff", Instant.now(), null)).isInstanceOf(NullPointerException.class);
    }
}
