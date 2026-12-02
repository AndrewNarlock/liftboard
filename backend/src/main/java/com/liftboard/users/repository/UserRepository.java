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
     * Finds a live account by username, ignoring case. A banned account is hidden from everyone, so
     * it is not found either.
     *
     * @param username the username
     * @return the account, if any
     */
    @Query("select u from User u where lower(u.username) = lower(:username)"
            + " and u.deletedAt is null and u.bannedAt is null")
    Optional<User> findLiveByUsername(@Param("username") String username);

    /**
     * Finds a live account by username, ignoring case, banned or not. For moderators only.
     *
     * @param username the username
     * @return the account, if any
     */
    @Query("select u from User u where lower(u.username) = lower(:username) and u.deletedAt is null")
    Optional<User> findByUsernameIncludingBanned(@Param("username") String username);

    /**
     * Finds live accounts whose username starts with a prefix, banned or not. For moderators only.
     *
     * @param prefix the lowercase start of a username, with {@code !}, {@code %} and {@code _}
     *     escaped by {@code !}
     * @param page how many to return (use the first page)
     * @return the accounts, in username order
     */
    @Query("select u from User u where lower(u.username) like concat(:prefix, '%') escape '!'"
            + " and u.deletedAt is null order by lower(u.username)")
    List<User> searchByUsernamePrefix(@Param("prefix") String prefix, Pageable page);

    /**
     * Reads whether an account may use the API: it exists, is not deleted and is not banned.
     *
     * @param id the user id
     * @return {@code true} if it may
     */
    @Query("select count(u) > 0 from User u where u.id = :id and u.deletedAt is null and u.bannedAt is null")
    boolean isActive(@Param("id") UUID id);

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
