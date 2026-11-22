package com.liftboard.users.repository;

import com.liftboard.users.domain.BodyWeightEntry;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Database access for body-weight history. Every method is scoped to one user. */
public interface BodyWeightRepository extends JpaRepository<BodyWeightEntry, UUID> {

    /**
     * Returns the most recent measurement.
     *
     * @param userId whose history
     * @return the latest entry, if any
     */
    Optional<BodyWeightEntry> findFirstByUserIdOrderByRecordedAtDesc(UUID userId);

    /**
     * Returns the whole history, newest first. Used by the data export.
     *
     * @param userId whose history
     * @return every entry
     */
    List<BodyWeightEntry> findAllByUserIdOrderByRecordedAtDesc(UUID userId);

    /**
     * Deletes the whole history in one statement.
     *
     * @param userId whose history
     * @return how many entries were deleted
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from BodyWeightEntry b where b.userId = :userId")
    int deleteAllForUser(@Param("userId") UUID userId);
}
