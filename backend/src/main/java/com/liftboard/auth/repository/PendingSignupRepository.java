package com.liftboard.auth.repository;

import com.liftboard.auth.domain.PendingSignup;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Database access for signups waiting for their code. */
public interface PendingSignupRepository extends JpaRepository<PendingSignup, UUID> {

    /**
     * Finds the pending signup for an email, ignoring case.
     *
     * @param email the address
     * @return the pending signup, if any
     */
    @Query("select p from PendingSignup p where lower(p.email) = lower(:email)")
    Optional<PendingSignup> findByEmail(@Param("email") String email);

    /**
     * Deletes pending signups whose code expired before a cut-off.
     *
     * @param cutoff the cut-off
     * @return how many were deleted
     */
    @Modifying
    @Query("delete from PendingSignup p where p.expiresAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") Instant cutoff);

    /**
     * Deletes the pending signup for an email, ignoring case.
     *
     * @param email the address
     * @return how many were deleted
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from PendingSignup p where lower(p.email) = lower(:email)")
    int deleteByEmail(@Param("email") String email);
}
