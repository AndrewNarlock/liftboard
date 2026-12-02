package com.liftboard.gyms.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Moderator decisions on gym submissions and the gyms they create or close. */
class GymReviewRulesTest {

    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");

    @Test
    void aSubmissionIsDecidedOnce() {
        GymSubmission submission = GymSubmission.report(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                ReportReason.CLOSED, null, NOW);
        assertThat(submission.reviewedAt()).isEmpty();
        submission.decide(true, NOW.plusSeconds(60));
        assertThat(submission.status()).isEqualTo(SubmissionStatus.APPROVED);
        assertThat(submission.reviewedAt()).contains(NOW.plusSeconds(60));
        assertThatThrownBy(() -> submission.decide(false, NOW)).isInstanceOf(IllegalStateException.class);

        GymSubmission other = GymSubmission.newGym(UUID.randomUUID(), UUID.randomUUID(), "New Gym", null,
                new GeoPoint(47.2, -122.5), null, NOW);
        other.decide(false, NOW);
        assertThat(other.status()).isEqualTo(SubmissionStatus.REJECTED);
    }

    @Test
    void anApprovedSuggestionBecomesAnOpenUserGym() {
        Gym gym = Gym.fromSuggestion(UUID.randomUUID(), "  New Gym ", "1 Main St", new GeoPoint(47.2, -122.5), NOW);
        assertThat(gym.source()).isEqualTo(GymSource.USER);
        assertThat(gym.status()).isEqualTo(GymStatus.ACTIVE);
        assertThat(gym.position()).isEqualTo(new GeoPoint(47.2, -122.5));
        assertThat(gym.osmId()).isEmpty();
        assertThat(gym.createdAt()).isEqualTo(NOW);
    }

    @Test
    void closingIsDoneOnce() {
        Gym gym = Gym.fromSuggestion(UUID.randomUUID(), "Gym", null, new GeoPoint(47.2, -122.5), NOW);
        assertThat(gym.close(NOW.plusSeconds(5))).isTrue();
        assertThat(gym.status()).isEqualTo(GymStatus.CLOSED);
        assertThat(gym.updatedAt()).isEqualTo(NOW.plusSeconds(5));
        assertThat(gym.close(NOW.plusSeconds(9))).isFalse();
    }
}
