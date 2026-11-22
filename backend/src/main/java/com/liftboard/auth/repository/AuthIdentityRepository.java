package com.liftboard.auth.repository;

import com.liftboard.auth.domain.AuthIdentity;
import com.liftboard.auth.domain.AuthProvider;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Database access for sign-in methods. */
public interface AuthIdentityRepository extends JpaRepository<AuthIdentity, UUID> {

    /**
     * Finds the identity a provider knows a person by.
     *
     * @param provider the provider
     * @param providerSubject the provider's stable id for the person
     * @return the identity, if any
     */
    Optional<AuthIdentity> findByProviderAndProviderSubject(AuthProvider provider, String providerSubject);

    /**
     * Finds a user's identity for one provider.
     *
     * @param userId the account
     * @param provider the provider
     * @return the identity, if any
     */
    Optional<AuthIdentity> findByUserIdAndProvider(UUID userId, AuthProvider provider);

    /**
     * Lists a user's sign-in methods.
     *
     * @param userId the account
     * @return every identity
     */
    List<AuthIdentity> findAllByUserIdOrderByCreatedAt(UUID userId);

    /**
     * Deletes every sign-in method of a user, so an Apple or Google account can sign up again.
     *
     * @param userId the account
     * @return how many were deleted
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from AuthIdentity i where i.userId = :userId")
    int deleteAllForUser(@Param("userId") UUID userId);
}
