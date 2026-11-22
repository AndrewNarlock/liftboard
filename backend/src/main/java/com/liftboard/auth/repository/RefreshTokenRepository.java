package com.liftboard.auth.repository;

import com.liftboard.auth.domain.RefreshToken;
import com.liftboard.auth.domain.RevokeReason;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Database access for refresh tokens. State changes are single conditional UPDATE statements, so
 * two requests racing with the same token cannot both succeed.
 */
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    /**
     * Finds a token by the SHA-256 of its value.
     *
     * @param tokenHash 32 bytes
     * @return the token, if any
     */
    Optional<RefreshToken> findByTokenHash(byte[] tokenHash);

    /**
     * Marks a token used, but only if it is still unused and unrevoked.
     *
     * @param id the token
     * @param now the current time
     * @return 1 if this call claimed the token, 0 if another request got there first
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken t set t.usedAt = :now where t.id = :id and t.usedAt is null and t.revokedAt is null")
    int claim(@Param("id") UUID id, @Param("now") Instant now);

    /**
     * Revokes every not-yet-revoked token in a family.
     *
     * @param familyId the family
     * @param reason why
     * @param now the current time
     * @return how many tokens were revoked
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken t set t.revokedAt = :now, t.revokeReason = :reason "
            + "where t.familyId = :familyId and t.revokedAt is null")
    int revokeFamily(@Param("familyId") UUID familyId, @Param("reason") RevokeReason reason, @Param("now") Instant now);

    /**
     * Revokes every not-yet-revoked token of a user.
     *
     * @param userId the account
     * @param reason why
     * @param now the current time
     * @return how many tokens were revoked
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken t set t.revokedAt = :now, t.revokeReason = :reason "
            + "where t.userId = :userId and t.revokedAt is null")
    int revokeAllForUser(@Param("userId") UUID userId, @Param("reason") RevokeReason reason, @Param("now") Instant now);

    /**
     * Lists a user's tokens that could still be exchanged, newest first. Used by the data export.
     *
     * @param userId the account
     * @param now the current time
     * @return active tokens
     */
    @Query("select t from RefreshToken t where t.userId = :userId and t.usedAt is null and t.revokedAt is null "
            + "and t.expiresAt > :now order by t.createdAt desc")
    List<RefreshToken> findActiveForUser(@Param("userId") UUID userId, @Param("now") Instant now);

    /**
     * Deletes tokens that expired before a cut-off. Revoked and used tokens are kept until then,
     * so reuse is still detected while the token could have been valid.
     *
     * @param cutoff tokens that expired before this time
     * @return how many were deleted
     */
    @Modifying
    @Query("delete from RefreshToken t where t.expiresAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") Instant cutoff);
}
