package com.liftboard.users.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.liftboard.common.text.ContentFilter;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Bans, clearing a profile, and slur-free usernames (docs/adr/0015). */
class UserModerationRulesTest {

    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");

    private static User user() {
        User user = User.create(UUID.randomUUID(), "a@example.com", "lifter_1", LocalDate.of(1990, 1, 1), Division.OPEN,
                NOW, NOW);
        user.changeDisplayName("Lifter", NOW);
        user.changeBio("Bio", NOW);
        user.changeAvatar("avatars/x.jpg", NOW);
        return user;
    }

    @Test
    void aBanCanBeLiftedAndIsNotRepeated() {
        User user = user();
        assertThat(user.isBanned()).isFalse();
        assertThat(user.ban("spam", NOW)).isTrue();
        assertThat(user.isBanned()).isTrue();
        assertThat(user.bannedAt()).isEqualTo(NOW);
        assertThat(user.banReason()).isEqualTo("spam");
        assertThat(user.ban("again", NOW.plusSeconds(5))).isFalse();
        assertThat(user.banReason()).isEqualTo("spam");
        assertThat(user.unban(NOW.plusSeconds(10))).isTrue();
        assertThat(user.isBanned()).isFalse();
        assertThat(user.banReason()).isNull();
        assertThat(user.unban(NOW.plusSeconds(20))).isFalse();
    }

    @Test
    void aBanReasonHasALimit() {
        assertThatThrownBy(() -> user().ban("x".repeat(User.MAX_BAN_REASON + 1), NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void clearingAProfileRemovesNameBioAndPhoto() {
        User user = user();
        user.clearProfileText(NOW);
        assertThat(user.displayName()).isNull();
        assertThat(user.bio()).isNull();
        assertThat(user.avatarKey()).isNull();
        assertThat(user.username()).isEqualTo("lifter_1");
    }

    @Test
    void usernamesWithSlursAreNotAvailable() throws Exception {
        String strongTerm;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                ContentFilter.class.getResourceAsStream(ContentFilter.TERMS_RESOURCE), StandardCharsets.UTF_8))) {
            strongTerm = reader.lines().map(String::strip).filter(l -> l.startsWith("!")).findFirst().orElseThrow()
                    .substring(1);
        }
        assertThat(UsernamePolicy.problemWith("xx" + strongTerm + "99")).contains("is not available");
        assertThat(UsernamePolicy.problemWith("squat_king_99")).isEmpty();
    }
}
