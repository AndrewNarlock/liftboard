package com.liftboard.leaderboard.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.liftboard.users.domain.Division;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Exhaustive checks of age groups and weight classes (docs/PLAN.md sections 5.3 and 6.3). */
class BracketsTest {

    @Test
    void everyAgeFrom18To120FallsInTheGroupThePlanDescribes() {
        for (int age = 18; age <= 120; age++) {
            String expected;
            if (age < 25) {
                expected = "18-24";
            } else if (age >= 60) {
                expected = "60+";
            } else {
                int low = 25 + ((age - 25) / 5) * 5;
                expected = low + "-" + (low + 4);
            }
            AgeGroup group = Brackets.ageGroup(age);
            assertThat(group.label()).as("age %d", age).isEqualTo(expected);
            assertThat(age).isBetween(group.minAge(), group.maxAge());
        }
    }

    @Test
    void birthdayEdgesMoveToTheNextGroup() {
        assertThat(Brackets.ageGroup(24)).isEqualTo(AgeGroup.AGE_18_24);
        assertThat(Brackets.ageGroup(25)).isEqualTo(AgeGroup.AGE_25_29);
        assertThat(Brackets.ageGroup(59)).isEqualTo(AgeGroup.AGE_55_59);
        assertThat(Brackets.ageGroup(60)).isEqualTo(AgeGroup.AGE_60_PLUS);
    }

    @Test
    void agesOutsideTheAccountRangeAreRefused() {
        assertThatThrownBy(() -> Brackets.ageGroup(17)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Brackets.ageGroup(121)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ageGroupsAreContiguousAndCoverEveryAccountAge() {
        AgeGroup[] groups = AgeGroup.values();
        assertThat(groups[0].minAge()).isEqualTo(18);
        assertThat(groups[groups.length - 1].maxAge()).isEqualTo(120);
        for (int i = 1; i < groups.length; i++) {
            assertThat(groups[i].minAge()).isEqualTo(groups[i - 1].maxAge() + 1);
        }
    }

    @Test
    void menAndWomenUseTheFederationClasses() {
        assertThat(codes(Division.MEN)).containsExactly("59", "66", "74", "83", "93", "105", "120", "120+");
        assertThat(codes(Division.WOMEN)).containsExactly("47", "52", "57", "63", "69", "76", "84", "84+");
        assertThat(codes(Division.OPEN)).as("open uses the men's classes (ADR 0010)").isEqualTo(codes(Division.MEN));
    }

    @Test
    void aClassIncludesItsUpperLimitAndNotItsLowerOne() {
        assertThat(Brackets.weightClass(Division.MEN, new BigDecimal("83.00")).code()).isEqualTo("83");
        assertThat(Brackets.weightClass(Division.MEN, new BigDecimal("83.01")).code()).isEqualTo("93");
        assertThat(Brackets.weightClass(Division.MEN, new BigDecimal("74.01")).code()).isEqualTo("83");
        assertThat(Brackets.weightClass(Division.MEN, new BigDecimal("25")).code()).isEqualTo("59");
        assertThat(Brackets.weightClass(Division.MEN, new BigDecimal("120.01")).code()).isEqualTo("120+");
        assertThat(Brackets.weightClass(Division.MEN, new BigDecimal("350")).code()).isEqualTo("120+");
        assertThat(Brackets.weightClass(Division.WOMEN, new BigDecimal("63")).code()).isEqualTo("63");
        assertThat(Brackets.weightClass(Division.WOMEN, new BigDecimal("84.5")).code()).isEqualTo("84+");
    }

    @ParameterizedTest
    @EnumSource(Division.class)
    void everyBodyWeightFallsInExactlyOneClass(Division division) {
        List<WeightClass> classes = Brackets.weightClasses(division);
        for (int hundredths = 2500; hundredths <= 35000; hundredths++) {
            BigDecimal weight = BigDecimal.valueOf(hundredths, 2);
            assertThat(classes.stream().filter(c -> c.contains(weight)).count()).as("%s kg", weight).isEqualTo(1);
        }
        assertThat(classes.getFirst().aboveKg()).isNull();
        assertThat(classes.getLast().upToKg()).isNull();
        assertThat(classes.getLast().label()).endsWith("+ kg");
    }

    @Test
    void classesAreFoundByCode() {
        assertThat(Brackets.weightClass(Division.WOMEN, "84+")).get().extracting(WeightClass::aboveKg)
                .isEqualTo(new BigDecimal("84"));
        assertThat(Brackets.weightClass(Division.WOMEN, "83")).isEmpty();
        assertThat(Brackets.weightClass(Division.MEN, "83")).get().extracting(WeightClass::label).isEqualTo("83 kg");
    }

    @Test
    void aClassMustHaveItsLimitsInOrder() {
        assertThatThrownBy(() -> new WeightClass(Division.MEN, "x", new BigDecimal("90"), new BigDecimal("80")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static List<String> codes(Division division) {
        return Brackets.weightClasses(division).stream().map(WeightClass::code).toList();
    }
}
