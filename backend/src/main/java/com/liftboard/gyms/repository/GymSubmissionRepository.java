package com.liftboard.gyms.repository;

import com.liftboard.gyms.domain.GymSubmission;
import com.liftboard.gyms.domain.ReportReason;
import com.liftboard.gyms.domain.SubmissionStatus;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Database access for gym submissions. Every user-facing method is scoped to one user. */
public interface GymSubmissionRepository extends JpaRepository<GymSubmission, UUID> {

    /**
     * Checks whether the user already has an open report of this problem with this gym.
     *
     * @param userId who reports
     * @param gymId the gym
     * @param reason the problem
     * @return {@code true} if one is still pending
     */
    @Query("select count(s) > 0 from GymSubmission s where s.userId = :userId and s.gymId = :gymId"
            + " and s.reason = :reason and s.status = com.liftboard.gyms.domain.SubmissionStatus.PENDING")
    boolean hasOpenReport(@Param("userId") UUID userId, @Param("gymId") UUID gymId,
            @Param("reason") ReportReason reason);

    /**
     * Lists submissions in one state, oldest first, for the moderator queue.
     *
     * @param status the state
     * @param page how many to return (use the first page)
     * @return the submissions
     */
    List<GymSubmission> findByStatusOrderByCreatedAtAsc(SubmissionStatus status, Pageable page);

    /**
     * Counts submissions in one state.
     *
     * @param status the state
     * @return the count
     */
    long countByStatus(SubmissionStatus status);

    /**
     * Returns everything the user sent, newest first. Used by the data export.
     *
     * @param userId whose submissions
     * @return the submissions
     */
    List<GymSubmission> findAllByUserIdOrderByCreatedAtDesc(UUID userId);

    /**
     * Deletes everything the user sent, in one statement.
     *
     * @param userId whose submissions
     * @return how many were deleted
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from GymSubmission s where s.userId = :userId")
    int deleteAllForUser(@Param("userId") UUID userId);
}
