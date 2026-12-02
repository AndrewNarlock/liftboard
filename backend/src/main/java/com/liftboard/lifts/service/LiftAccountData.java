package com.liftboard.lifts.service;

import com.liftboard.lifts.domain.Lift;
import com.liftboard.lifts.repository.LiftRepository;
import com.liftboard.common.account.AccountDeletedEvent;
import com.liftboard.common.account.PersonalDataContributor;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The lifts feature's part in account deletion and data export. Lifts are personal data (they hold
 * the lifter's age and body weight at the time), so they are exported in full and deleted with the
 * account, which also removes the lifter from every board and record.
 */
@Component
public class LiftAccountData implements PersonalDataContributor {

    private final LiftRepository lifts;

    /**
     * Creates the component.
     *
     * @param lifts lift records
     */
    public LiftAccountData(LiftRepository lifts) {
        this.lifts = lifts;
    }

    /**
     * Deletes every lift of the deleted account, inside the deleting transaction. Gym records go
     * with them through the foreign key.
     *
     * @param event the deletion
     */
    @EventListener
    public void onAccountDeleted(AccountDeletedEvent event) {
        lifts.deleteAllForUser(event.userId());
    }

    @Override
    public String sectionName() {
        return "lifts";
    }

    @Override
    @Transactional(readOnly = true)
    public Object exportFor(UUID userId) {
        return lifts.findAllByUserIdOrderByPerformedAtDesc(userId).stream().map(LiftAccountData::exported).toList();
    }

    private static ExportedLift exported(Lift l) {
        return new ExportedLift(l.id(), l.gymId(), l.liftType().name(), l.weightKg(), l.reps(), l.e1rmKg(),
                l.bodyweightKgAtLift(), l.ageAtLift(), l.divisionAtLift().name(), l.verificationStatus().name(),
                l.farFromGym().orElse(null), l.note().orElse(null), l.performedAt());
    }

    /**
     * One lift in the export, including the private snapshot, because the export goes to its owner.
     *
     * @param id the lift
     * @param gymId where
     * @param liftType which lift
     * @param weightKg the weight
     * @param reps the reps
     * @param e1rmKg the estimated one-rep max
     * @param bodyWeightKgAtLift the lifter's body weight at the time
     * @param ageAtLift the lifter's age at the time
     * @param divisionAtLift the lifter's division at the time
     * @param verificationStatus which board
     * @param farFromGym whether the phone was more than 300 m from the gym, if a location was sent
     * @param note the note
     * @param performedAt when
     */
    public record ExportedLift(UUID id, UUID gymId, String liftType, BigDecimal weightKg, int reps, BigDecimal e1rmKg,
            BigDecimal bodyWeightKgAtLift, int ageAtLift, String divisionAtLift, String verificationStatus,
            Boolean farFromGym, String note, Instant performedAt) {
    }
}
