package com.liftboard.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.liftboard.common.id.Ids;
import com.liftboard.users.domain.Division;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Password, code, identity and refresh-token rules. */
class AuthRulesTest {

    private static final Instant NOW = Instant.parse("2026-11-22T12:00:00Z");
    private static final String HASH = "$argon2id$v=19$m=19456,t=2,p=1$c2FsdA$aGFzaA";

    @Nested
    class Passwords {

        @Test
        void theCommonPasswordListIsLoaded() {
            assertThat(PasswordPolicy.commonPasswordCount()).isGreaterThan(1000);
        }

        @ParameterizedTest
        @ValueSource(strings = {"correct horse battery", "Tr0ub4dor&3xyz", "ünïcödé pässwörd"})
        void acceptsLongUncommonPasswords(String password) {
            assertThat(PasswordPolicy.problemWith(password, "sam@example.com", "sam_lifts")).isEmpty();
        }

        @Test
        void enforcesLengthByCharactersNotBytes() {
            assertThat(PasswordPolicy.problemWith("123456789", null, null)).contains("must be at least 10 characters");
            assertThat(PasswordPolicy.problemWith("x".repeat(129), null, null)).contains("must be at most 128 characters");
            // 128 emoji are 256 UTF-16 chars but 128 characters, so they are allowed.
            assertThat(PasswordPolicy.problemWith("🏋".repeat(128), null, null)).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"1234567890", "PASSWORD123", "qwertyuiop"})
        void rejectsCommonPasswordsIgnoringCase(String password) {
            assertThat(PasswordPolicy.problemWith(password, null, null)).hasValueSatisfying(
                    p -> assertThat(p).contains("too common"));
        }

        @Test
        void rejectsTheUsersOwnEmailOrUsername() {
            assertThat(PasswordPolicy.problemWith("Sam@Example.com", "sam@example.com", null)).isPresent();
            assertThat(PasswordPolicy.problemWith("sam_lifts_99", null, "SAM_LIFTS_99")).isPresent();
            assertThat(PasswordPolicy.problemWith(null, null, null)).contains("is required");
        }
    }

    @Nested
    class Codes {

        private final byte[] right = new byte[32];
        private final byte[] wrong = filled((byte) 1);

        @Test
        void aPendingSignupCountsWrongAttemptsAndDiesAfterTheLimit() {
            PendingSignup signup = new PendingSignup(Ids.newId(), "a@example.com", "sam", HASH,
                    LocalDate.parse("1990-01-01"), Division.OPEN, right, NOW, NOW.plus(Duration.ofMinutes(15)));

            for (int i = 0; i < 5; i++) {
                assertThat(signup.check(wrong, 5, NOW)).isEqualTo(CodeCheck.WRONG);
            }
            assertThat(signup.check(right, 5, NOW)).isEqualTo(CodeCheck.TOO_MANY_ATTEMPTS);
            assertThat(signup.attempts()).isEqualTo(6);

            signup.replaceCode(wrong, NOW, NOW.plus(Duration.ofMinutes(15)));
            assertThat(signup.attempts()).isZero();
            assertThat(signup.check(wrong, 5, NOW)).isEqualTo(CodeCheck.ACCEPTED);
        }

        @Test
        void anExpiredCodeIsRefusedEvenIfCorrect() {
            PendingSignup signup = new PendingSignup(Ids.newId(), "a@example.com", "sam", HASH,
                    LocalDate.parse("1990-01-01"), Division.OPEN, right, NOW, NOW.plus(Duration.ofMinutes(15)));
            assertThat(signup.check(right, 5, NOW.plus(Duration.ofMinutes(15)))).isEqualTo(CodeCheck.EXPIRED);
        }

        @Test
        void aOneTimeCodeWorksOnce() {
            OneTimeCode code = new OneTimeCode(Ids.newId(), Ids.newId(), CodePurpose.PASSWORD_RESET, right, NOW,
                    NOW.plus(Duration.ofMinutes(15)));

            assertThat(code.use(wrong, 5, NOW)).isEqualTo(CodeCheck.WRONG);
            assertThat(code.use(right, 5, NOW)).isEqualTo(CodeCheck.ACCEPTED);
            assertThat(code.consumedAt()).isEqualTo(NOW);
            assertThat(code.use(right, 5, NOW)).isEqualTo(CodeCheck.EXPIRED);
        }

        @Test
        void aRetiredCodeNoLongerWorks() {
            OneTimeCode code = new OneTimeCode(Ids.newId(), Ids.newId(), CodePurpose.PASSWORD_RESET, right, NOW,
                    NOW.plus(Duration.ofMinutes(15)));
            code.retire(NOW);
            code.retire(NOW.plusSeconds(5));
            assertThat(code.consumedAt()).isEqualTo(NOW);
            assertThat(code.use(right, 5, NOW)).isEqualTo(CodeCheck.EXPIRED);
        }

        private static byte[] filled(byte value) {
            byte[] bytes = new byte[32];
            java.util.Arrays.fill(bytes, value);
            return bytes;
        }
    }

    @Nested
    class Identities {

        @Test
        void passwordIdentitiesUseTheUserIdAsSubjectAndOnlyAcceptArgon2id() {
            UUID user = Ids.newId();
            AuthIdentity identity = AuthIdentity.password(Ids.newId(), user, HASH, NOW);
            assertThat(identity.provider()).isEqualTo(AuthProvider.PASSWORD);
            assertThat(identity.userId()).isEqualTo(user);
            assertThatThrownBy(() -> AuthIdentity.password(Ids.newId(), user, "$2a$10$bcrypt", NOW))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> identity.changePassword("plain text")).isInstanceOf(IllegalArgumentException.class);
            identity.changePassword(HASH + "x");
            identity.markUsed(NOW.plusSeconds(1));
            assertThat(identity.lastUsedAt()).isEqualTo(NOW.plusSeconds(1));
        }

        @Test
        void socialIdentitiesHaveNoPassword() {
            AuthIdentity apple = AuthIdentity.social(Ids.newId(), Ids.newId(), AuthProvider.APPLE, "001.abc", NOW);
            assertThat(apple.passwordHash()).isNull();
            assertThatThrownBy(() -> apple.changePassword(HASH)).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> AuthIdentity.social(Ids.newId(), Ids.newId(), AuthProvider.PASSWORD, "x", NOW))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    class RefreshTokens {

        @Test
        void aFreshTokenIsActiveUntilItExpires() {
            RefreshToken token = new RefreshToken(Ids.newId(), Ids.newId(), Ids.newId(), new byte[32], "phone", NOW,
                    NOW.plus(Duration.ofDays(30)));
            assertThat(token.isActive(NOW)).isTrue();
            assertThat(token.isActive(NOW.plus(Duration.ofDays(30)))).isFalse();
            assertThat(token.isReplay()).isFalse();
            assertThat(token.deviceInfo()).isEqualTo("phone");
        }

        @Test
        void onlyAcceptsSha256Hashes() {
            assertThatThrownBy(() -> new RefreshToken(Ids.newId(), Ids.newId(), Ids.newId(), new byte[16], null, NOW, NOW))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
