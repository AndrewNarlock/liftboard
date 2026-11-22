package com.liftboard.users.repository;

import com.liftboard.users.domain.User;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Database access for users. Email and username lookups compare in lowercase, which matches the
 * unique indexes on {@code lower(email)} and {@code lower(username)}, so they use those indexes.
 */
public interface UserRepository extends JpaRepository<User, UUID> {

    /**
     * Finds a live (not deleted) account by email, ignoring case.
     *
     * @param email the address
     * @return the account, if any
     */
    @Query("select u from User u where lower(u.email) = lower(:email) and u.deletedAt is null")
    Optional<User> findLiveByEmail(@Param("email") String email);

    /**
     * Finds a live account by username, ignoring case.
     *
     * @param username the username
     * @return the account, if any
     */
    @Query("select u from User u where lower(u.username) = lower(:username) and u.deletedAt is null")
    Optional<User> findLiveByUsername(@Param("username") String username);

    /**
     * Checks whether any account, live or deleted, holds this username, ignoring case.
     *
     * @param username the username
     * @return {@code true} if it is taken
     */
    @Query("select count(u) > 0 from User u where lower(u.username) = lower(:username)")
    boolean usernameTaken(@Param("username") String username);

    /**
     * Checks whether any account, live or deleted, holds this email, ignoring case.
     *
     * @param email the address
     * @return {@code true} if it is taken
     */
    @Query("select count(u) > 0 from User u where lower(u.email) = lower(:email)")
    boolean emailTaken(@Param("email") String email);

    /**
     * Lists accounts deleted before a cut-off, oldest first, for the purge job.
     *
     * @param cutoff accounts deleted before this time
     * @param page how many ids to return (use the first page)
     * @return their ids
     */
    @Query("select u.id from User u where u.deletedAt < :cutoff order by u.deletedAt")
    List<UUID> findIdsDeletedBefore(@Param("cutoff") Instant cutoff, Pageable page);
}
