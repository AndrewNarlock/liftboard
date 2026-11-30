package com.liftboard.users.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.liftboard.common.id.Ids;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Username, age, profile and body-weight rules. */
class UserRulesTest {

    private static final Instant NOW = Instant.parse("2026-11-22T12:00:00Z");
    private static final LocalDate TODAY = LocalDate.parse("2026-11-22");

    @Nested
    class Usernames {

        @ParameterizedTest
        @ValueSource(strings = {"abc", "Sam_Lifts", "a1234567890123456789", "___"})
        void acceptsValidNames(String name) {
            assertThat(UsernamePolicy.problemWith(name)).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"ab", "a12345678901234567890", "sam lifts", "sam-lifts", "sám", ""})
        void rejectsBadFormats(String name) {
            assertThat(UsernamePolicy.problemWith(name)).contains("must be 3-20 letters, digits or underscores");
        }

        @ParameterizedTest
        @ValueSource(strings = {"admin", "ADMIN", "LiftBoard", "support", "moderator", "deleted_abc", "search",
            "Suggestions"})
        void rejectsReservedNames(String name) {
            assertThat(UsernamePolicy.problemWith(name)).contains("is not available");
        }

        @Test
        void rejectsNull() {
            assertThat(UsernamePolicy.problemWith(null)).isPresent();
        }
    }

    @Nested
    class Ages {

        @Test
        void eighteenTodayIsAllowedEighteenTomorrowIsNot() {
            assertThat(AgePolicy.problemWith(TODAY.minusYears(18), TODAY)).isEmpty();
            assertThat(AgePolicy.problemWith(TODAY.minusYears(18).plusDays(1), TODAY))
                    .hasValueSatisfying(p -> assertThat(p).contains("at least 18"));
        }

        @Test
        void leapDayBirthdaysCountFromTheFirstOfMarch() {
            LocalDate born = LocalDate.parse("2008-02-29");
            assertThat(AgePolicy.ageOn(born, LocalDate.parse("2026-02-28"))).isEqualTo(17);
            assertThat(AgePolicy.ageOn(born, LocalDate.parse("2026-03-01"))).isEqualTo(18);
        }

        @Test
        void rejectsMissingFutureAndImpossibleDates() {
            assertThat(AgePolicy.problemWith(null, TODAY)).contains("is required");
            assertThat(AgePolicy.problemWith(TODAY.plusDays(1), TODAY)).contains("must be in the past");
            assertThat(AgePolicy.problemWith(TODAY.minusYears(121), TODAY)).contains("is not a valid birth date");
            assertThat(AgePolicy.problemWith(TODAY.minusYears(120), TODAY)).isEmpty();
        }
    }

    @Nested
    class Users {

        private User newUser() {
            return User.create(Ids.newId(), "sam@example.com", "sam_lifts", TODAY.minusYears(30), Division.OPEN, NOW, NOW);
        }

        @Test
        void startsWithPrivacyFriendlyDefaults() {
            User user = newUser();
            assertThat(user.unitPreference()).isEqualTo(UnitPreference.KG);
            assertThat(user.profileVisibility()).isEqualTo(ProfileVisibility.PUBLIC);
            assertThat(user.showOnLeaderboards()).isTrue();
            assertThat(user.isDeleted()).isFalse();
            assertThat(user.isNew()).isTrue();
            assertThat(user.emailVerifiedAt()).isEqualTo(NOW);
        }

        @Test
        void anonymizeWipesEveryPersonalField() {
            User user = newUser();
            user.changeBio("bio", NOW);
            user.changeDisplayName("Sam", NOW);
            user.changeHeight(180, NOW);
            user.changeAvatar("avatars/x.jpg", NOW);

            user.anonymize(NOW.plusSeconds(1));

            assertThat(user.email()).isNull();
            assertThat(user.displayName()).isNull();
            assertThat(user.bio()).isNull();
            assertThat(user.avatarKey()).isNull();
            assertThat(user.birthDate()).isNull();
            assertThat(user.heightCm()).isNull();
            assertThat(user.division()).isNull();
            assertThat(user.showOnLeaderboards()).isFalse();
            assertThat(user.isDeleted()).isTrue();
            assertThat(user.username()).matches("deleted_[0-9a-f]{12}")
                    .matches(UsernamePolicy.FORMAT.pattern());
        }

        @Test
        void editsAreCheckedAndStamped() {
            User user = newUser();
            Instant later = NOW.plusSeconds(60);
            user.changeUnitPreference(UnitPreference.LB, later);
            user.changeProfileVisibility(ProfileVisibility.FOLLOWERS, later);
            user.changeHideBodyStats(true, later);
            user.changeShowOnLeaderboards(false, later);
            user.changeDivision(Division.WOMEN, later);
            user.changeBirthDate(TODAY.minusYears(40), later);
            user.changeHeight(null, later);

            assertThat(user.updatedAt()).isEqualTo(later);
            assertThat(user.unitPreference()).isEqualTo(UnitPreference.LB);
            assertThat(user.hideBodyStats()).isTrue();
            assertThat(user.division()).isEqualTo(Division.WOMEN);
            assertThatThrownBy(() -> user.changeHeight(99, later)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> user.changeHeight(251, later)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> user.changeBio("x".repeat(301), later)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> user.changeDisplayName("x".repeat(51), later))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void entitiesAreEqualByIdOnly() {
            UUID id = Ids.newId();
            User a = User.create(id, "a@example.com", "aaa", TODAY.minusYears(30), Division.MEN, NOW, NOW);
            User b = User.create(id, "b@example.com", "bbb", TODAY.minusYears(30), Division.MEN, NOW, NOW);
            assertThat(a).isEqualTo(b).hasSameHashCodeAs(b).isNotEqualTo(newUser());
        }
    }

    @Nested
    class BodyWeights {

        @Test
        void roundsToTwoDecimalsAndChecksTheRange() {
            BodyWeightEntry entry = new BodyWeightEntry(Ids.newId(), Ids.newId(), new BigDecimal("82.456"), NOW, NOW);
            assertThat(entry.weightKg()).isEqualByComparingTo("82.46");
            assertThatThrownBy(() -> new BodyWeightEntry(Ids.newId(), Ids.newId(), new BigDecimal("24.99"), NOW, NOW))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new BodyWeightEntry(Ids.newId(), Ids.newId(), new BigDecimal("350.01"), NOW, NOW))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
