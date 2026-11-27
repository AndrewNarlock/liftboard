package com.liftboard.lifts.repository;

import com.liftboard.lifts.domain.Lift;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Database access for lifts. Lookups by id also take the owner, so a lift can only be found by the
 * user it belongs to. Lists and stats are in {@link LiftQueries}.
 */
public interface LiftRepository extends JpaRepository<Lift, UUID> {

    /**
     * Finds a lift that belongs to a user.
     *
     * @param id the lift
     * @param userId the owner
     * @return the lift, or empty if it does not exist or belongs to someone else
     */
    Optional<Lift> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Counts a user's lifts performed after a time, for the daily limit.
     *
     * @param userId the user
     * @param after the start of the window
     * @return how many
     */
    long countByUserIdAndPerformedAtAfter(UUID userId, Instant after);

    /**
     * Finds the oldest lift in the daily window, to tell the user when they can log again.
     *
     * @param userId the user
     * @param after the start of the window
     * @return the oldest lift after that time
     */
    Optional<Lift> findFirstByUserIdAndPerformedAtAfterOrderByPerformedAtAsc(UUID userId, Instant after);

    /**
     * Returns every lift of a user, newest first. Used by the data export.
     *
     * @param userId the user
     * @return the lifts
     */
    List<Lift> findAllByUserIdOrderByPerformedAtDesc(UUID userId);

    /**
     * Deletes every lift of a user in one statement. Their gym records go with them (foreign key).
     *
     * @param userId the user
     * @return how many lifts were deleted
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Lift l where l.userId = :userId")
    int deleteAllForUser(@Param("userId") UUID userId);
}
