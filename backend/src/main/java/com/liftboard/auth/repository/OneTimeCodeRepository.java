package com.liftboard.auth.repository;

import com.liftboard.auth.domain.CodePurpose;
import com.liftboard.auth.domain.OneTimeCode;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Database access for one-time codes. */
public interface OneTimeCodeRepository extends JpaRepository<OneTimeCode, UUID> {

    /**
     * Finds the live (not consumed) code for a user and purpose.
     *
     * @param userId the account
     * @param purpose what it is for
     * @return the code, if any
     */
    @Query("select c from OneTimeCode c where c.userId = :userId and c.purpose = :purpose and c.consumedAt is null")
    Optional<OneTimeCode> findLive(@Param("userId") UUID userId, @Param("purpose") CodePurpose purpose);

    /**
     * Deletes every code of a user.
     *
     * @param userId the account
     * @return how many were deleted
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from OneTimeCode c where c.userId = :userId")
    int deleteAllForUser(@Param("userId") UUID userId);

    /**
     * Deletes codes that expired before a cut-off.
     *
     * @param cutoff the cut-off
     * @return how many were deleted
     */
    @Modifying
    @Query("delete from OneTimeCode c where c.expiresAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") Instant cutoff);
}
