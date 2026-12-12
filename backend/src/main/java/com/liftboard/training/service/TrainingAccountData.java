package com.liftboard.training.service;

import com.liftboard.common.account.AccountDeletedEvent;
import com.liftboard.common.account.PersonalDataContributor;
import com.liftboard.training.domain.Exercise;
import com.liftboard.training.domain.Routine;
import com.liftboard.training.domain.Workout;
import com.liftboard.training.repository.TrainingQueries;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The tracker's part in account deletion and data export: the user's own exercises, routines and
 * workouts are exported in full and deleted with the account.
 */
@Component
public class TrainingAccountData implements PersonalDataContributor {

    /** Workouts loaded per query, to keep the number of query parameters small. */
    static final int EXPORT_BATCH = 500;

    private final TrainingQueries queries;

    /**
     * Creates the component.
     *
     * @param queries tracker data
     */
    public TrainingAccountData(TrainingQueries queries) {
        this.queries = queries;
    }

    /**
     * Deletes everything the account stored in the tracker, inside the deleting transaction.
     *
     * @param event the deletion
     */
    @EventListener
    public void onAccountDeleted(AccountDeletedEvent event) {
        queries.deleteAllForUser(event.userId());
    }

    @Override
    public String sectionName() {
        return "training";
    }

    @Override
    @Transactional(readOnly = true)
    public Object exportFor(UUID userId) {
        List<Exercise> own = queries.exercises(userId).stream().filter(e -> !e.builtIn()).toList();
        List<Routine> routines = queries.routineIds(userId).stream()
                .map(id -> queries.routine(userId, id))
                .flatMap(Optional::stream)
                .toList();
        List<UUID> workoutIds = queries.workoutIds(userId);
        List<Workout> workouts = new ArrayList<>(workoutIds.size());
        for (int from = 0; from < workoutIds.size(); from += EXPORT_BATCH) {
            workouts.addAll(queries.workouts(userId, workoutIds.subList(from,
                    Math.min(from + EXPORT_BATCH, workoutIds.size()))));
        }
        return new ExportedTraining(own, routines, workouts);
    }

    /**
     * The tracker's section of the export.
     *
     * @param exercises the exercises the user added
     * @param routines their routines
     * @param workouts their workouts, newest first
     */
    public record ExportedTraining(List<Exercise> exercises, List<Routine> routines, List<Workout> workouts) {
    }
}
