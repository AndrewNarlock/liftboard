package com.liftboard.moderation.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The automatic hiding rule chosen at the start of Phase 5 (docs/adr/0015). */
class ModerationRulesTest {

    @ParameterizedTest
    @EnumSource(value = ReportTargetType.class, names = {"POST", "COMMENT"})
    void postsAndCommentsHideAtThreeDifferentReporters(ReportTargetType type) {
        assertThat(ModerationRules.shouldAutoHide(type, 2, false)).isFalse();
        assertThat(ModerationRules.shouldAutoHide(type, ModerationRules.AUTO_HIDE_REPORTERS, false)).isTrue();
        assertThat(ModerationRules.shouldAutoHide(type, 10, false)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = ReportTargetType.class, names = {"USER", "LIFT"})
    void profilesAndLiftsWaitForAPerson(ReportTargetType type) {
        assertThat(ModerationRules.shouldAutoHide(type, 50, false)).isFalse();
        assertThat(type.hiddenByReports()).isFalse();
    }

    @Test
    void aModeratorsDecisionIsFinal() {
        assertThat(ModerationRules.shouldAutoHide(ReportTargetType.POST, 50, true)).isFalse();
    }

    @Test
    void theTargetsAreAsTheUserChose() {
        assertThat(ModerationRules.AUTO_HIDE_REPORTERS).isEqualTo(3);
        assertThat(ModerationRules.RESPONSE_TARGET_HOURS).isEqualTo(24);
    }
}
