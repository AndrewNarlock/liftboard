package com.liftboard.gyms.service;

import com.liftboard.gyms.domain.GymSubmission;
import com.liftboard.gyms.repository.GymSubmissionRepository;
import com.liftboard.common.account.AccountDeletedEvent;
import com.liftboard.common.account.PersonalDataContributor;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The gyms feature's part in account deletion and data export: what a user sent about gyms is
 * theirs, so it is exported, and deleted with the account.
 */
@Component
public class GymAccountData implements PersonalDataContributor {

    private final GymSubmissionRepository submissions;

    /**
     * Creates the component.
     *
     * @param submissions submission records
     */
    public GymAccountData(GymSubmissionRepository submissions) {
        this.submissions = submissions;
    }

    /**
     * Deletes everything the deleted account sent, inside the deleting transaction.
     *
     * @param event the deletion
     */
    @EventListener
    public void onAccountDeleted(AccountDeletedEvent event) {
        submissions.deleteAllForUser(event.userId());
    }

    @Override
    public String sectionName() {
        return "gymSubmissions";
    }

    @Override
    @Transactional(readOnly = true)
    public Object exportFor(UUID userId) {
        return submissions.findAllByUserIdOrderByCreatedAtDesc(userId).stream().map(GymAccountData::exported).toList();
    }

    private static ExportedSubmission exported(GymSubmission s) {
        return new ExportedSubmission(s.id(), s.kind().name(), s.gymId().orElse(null),
                s.reason().map(Enum::name).orElse(null), s.name().orElse(null), s.address().orElse(null),
                s.position().map(p -> List.of(p.latitude(), p.longitude())).orElse(null), s.note().orElse(null),
                s.status().name(), s.createdAt());
    }

    /**
     * One submission in the export.
     *
     * @param id the submission
     * @param kind {@code NEW_GYM} or {@code REPORT}
     * @param gymId the reported gym, for a report
     * @param reason what was wrong, for a report
     * @param name the suggested name, for a missing gym
     * @param address the suggested address
     * @param position latitude and longitude, for a missing gym
     * @param note the user's note
     * @param status where it is in review
     * @param createdAt when it was sent
     */
    public record ExportedSubmission(UUID id, String kind, UUID gymId, String reason, String name, String address,
            List<Double> position, String note, String status, Instant createdAt) {
    }
}
