package com.liftboard.users.domain;

import com.liftboard.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

/**
 * A LiftBoard account and its profile.
 *
 * <p>Birth date, height and body weight are private: they are returned only to their owner and are
 * used to place lifts in brackets. Deleting an account wipes every personal field at once; the row
 * itself stays for 30 days so other features can finish removing their data, then it is purged.
 */
@Entity
@Table(name = "users")
public class User extends BaseEntity {

    /** Longest display name. */
    public static final int MAX_DISPLAY_NAME = 50;
    /** Longest bio. */
    public static final int MAX_BIO = 300;
    /** Shortest allowed height in centimetres. */
    public static final int MIN_HEIGHT_CM = 100;
    /** Tallest allowed height in centimetres. */
    public static final int MAX_HEIGHT_CM = 250;
    /** Longest moderator note on a ban. */
    public static final int MAX_BAN_REASON = 500;

    @Column(name = "email")
    private String email;

    @Column(name = "username", nullable = false)
    private String username;

    @Column(name = "display_name")
    private String displayName;

    @Column(name = "bio")
    private String bio;

    @Column(name = "avatar_key")
    private String avatarKey;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "division")
    private Division division;

    @Column(name = "height_cm")
    private Short heightCm;

    @Enumerated(EnumType.STRING)
    @Column(name = "unit_pref", nullable = false)
    private UnitPreference unitPreference = UnitPreference.KG;

    @Enumerated(EnumType.STRING)
    @Column(name = "profile_visibility", nullable = false)
    private ProfileVisibility profileVisibility = ProfileVisibility.PUBLIC;

    @Column(name = "hide_body_stats", nullable = false)
    private boolean hideBodyStats;

    @Column(name = "show_on_leaderboards", nullable = false)
    private boolean showOnLeaderboards = true;

    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "banned_at")
    private Instant bannedAt;

    @Column(name = "ban_reason")
    private String banReason;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    /** For JPA only. */
    protected User() {
    }

    private User(UUID id, String email, String username, LocalDate birthDate, Division division,
            Instant emailVerifiedAt, Instant now) {
        super(id);
        this.email = Objects.requireNonNull(email, "email");
        this.username = Objects.requireNonNull(username, "username");
        this.birthDate = Objects.requireNonNull(birthDate, "birthDate");
        this.division = Objects.requireNonNull(division, "division");
        this.emailVerifiedAt = Objects.requireNonNull(emailVerifiedAt, "emailVerifiedAt");
        this.createdAt = now;
        this.updatedAt = now;
    }

    /**
     * Creates a new account. Every account starts with a verified email: password signups prove it
     * with a code, and Apple and Google vouch for it.
     *
     * @param id the new id
     * @param email the verified email address
     * @param username an available, valid username
     * @param birthDate a birth date that passed {@link AgePolicy}
     * @param division the chosen division
     * @param emailVerifiedAt when the email was verified
     * @param now the current time
     * @return the new, unsaved user
     */
    public static User create(UUID id, String email, String username, LocalDate birthDate, Division division,
            Instant emailVerifiedAt, Instant now) {
        return new User(id, email, username, birthDate, division, emailVerifiedAt, now);
    }

    /**
     * Wipes every personal field and marks the account deleted. The username is replaced by a
     * unique placeholder, so the original name is free for someone else.
     *
     * @param now the current time
     */
    public void anonymize(Instant now) {
        // 48 random bits of the id: unique in practice, and fits the 20-character username limit.
        String suffix = HexFormat.of().toHexDigits(id().getLeastSignificantBits()).substring(4);
        this.email = null;
        this.username = UsernamePolicy.DELETED_PREFIX + suffix;
        this.displayName = null;
        this.bio = null;
        this.avatarKey = null;
        this.birthDate = null;
        this.division = null;
        this.heightCm = null;
        this.hideBodyStats = true;
        this.showOnLeaderboards = false;
        this.profileVisibility = ProfileVisibility.FOLLOWERS;
        this.deletedAt = now;
        this.updatedAt = now;
    }

    /**
     * Returns whether the account has been deleted.
     *
     * @return {@code true} after {@link #anonymize}
     */
    public boolean isDeleted() {
        return deletedAt != null;
    }

    /**
     * Bans the account (docs/adr/0015). The caller revokes its sessions; every read hides its
     * profile, posts, comments and board rows while it stays banned. Banning again changes nothing.
     *
     * @param reason the moderator's note, never shown to other users; at most {@link #MAX_BAN_REASON}
     *     characters
     * @param now the current time
     * @return {@code true} if the account was not banned before
     */
    public boolean ban(String reason, Instant now) {
        requireLength(reason, MAX_BAN_REASON, "reason");
        if (bannedAt != null) {
            return false;
        }
        this.bannedAt = Objects.requireNonNull(now, "now");
        this.banReason = reason;
        touch(now);
        return true;
    }

    /**
     * Lifts a ban. Everything the account made becomes visible again.
     *
     * @param now the current time
     * @return {@code true} if the account was banned before
     */
    public boolean unban(Instant now) {
        if (bannedAt == null) {
            return false;
        }
        this.bannedAt = null;
        this.banReason = null;
        touch(now);
        return true;
    }

    /**
     * Returns whether the account is banned.
     *
     * @return {@code true} between {@link #ban} and {@link #unban}
     */
    public boolean isBanned() {
        return bannedAt != null;
    }

    /**
     * Clears the display name, bio and avatar, for a moderator removing an offensive profile. The
     * caller deletes the avatar file.
     *
     * @param now the current time
     */
    public void clearProfileText(Instant now) {
        this.displayName = null;
        this.bio = null;
        this.avatarKey = null;
        touch(now);
    }

    /**
     * Changes the display name.
     *
     * @param displayName the cleaned name, or {@code null} to clear it
     * @param now the current time
     */
    public void changeDisplayName(String displayName, Instant now) {
        requireLength(displayName, MAX_DISPLAY_NAME, "displayName");
        this.displayName = displayName;
        touch(now);
    }

    /**
     * Changes the bio.
     *
     * @param bio the cleaned bio, or {@code null} to clear it
     * @param now the current time
     */
    public void changeBio(String bio, Instant now) {
        requireLength(bio, MAX_BIO, "bio");
        this.bio = bio;
        touch(now);
    }

    /**
     * Changes the birth date. Lifts keep the age recorded when they were performed.
     *
     * @param birthDate a birth date that passed {@link AgePolicy}
     * @param now the current time
     */
    public void changeBirthDate(LocalDate birthDate, Instant now) {
        this.birthDate = Objects.requireNonNull(birthDate, "birthDate");
        touch(now);
    }

    /**
     * Changes the division. Lifts keep the division recorded when they were performed.
     *
     * @param division the new division
     * @param now the current time
     */
    public void changeDivision(Division division, Instant now) {
        this.division = Objects.requireNonNull(division, "division");
        touch(now);
    }

    /**
     * Changes the height.
     *
     * @param heightCm centimetres between {@link #MIN_HEIGHT_CM} and {@link #MAX_HEIGHT_CM}, or
     *     {@code null} to clear it
     * @param now the current time
     */
    public void changeHeight(Integer heightCm, Instant now) {
        if (heightCm != null && (heightCm < MIN_HEIGHT_CM || heightCm > MAX_HEIGHT_CM)) {
            throw new IllegalArgumentException("heightCm out of range");
        }
        this.heightCm = heightCm == null ? null : heightCm.shortValue();
        touch(now);
    }

    /**
     * Changes how weights are shown in the app.
     *
     * @param unitPreference kilograms or pounds
     * @param now the current time
     */
    public void changeUnitPreference(UnitPreference unitPreference, Instant now) {
        this.unitPreference = Objects.requireNonNull(unitPreference, "unitPreference");
        touch(now);
    }

    /**
     * Changes who can see the profile.
     *
     * @param visibility public or followers only
     * @param now the current time
     */
    public void changeProfileVisibility(ProfileVisibility visibility, Instant now) {
        this.profileVisibility = Objects.requireNonNull(visibility, "visibility");
        touch(now);
    }

    /**
     * Changes whether age group and weight class are hidden from others.
     *
     * @param hide {@code true} to hide them
     * @param now the current time
     */
    public void changeHideBodyStats(boolean hide, Instant now) {
        this.hideBodyStats = hide;
        touch(now);
    }

    /**
     * Changes whether the user's lifts appear on gym leaderboards.
     *
     * @param show {@code true} to appear
     * @param now the current time
     */
    public void changeShowOnLeaderboards(boolean show, Instant now) {
        this.showOnLeaderboards = show;
        touch(now);
    }

    /**
     * Sets or clears the avatar.
     *
     * @param avatarKey the storage key of the re-encoded image, or {@code null} for none
     * @param now the current time
     */
    public void changeAvatar(String avatarKey, Instant now) {
        this.avatarKey = avatarKey;
        touch(now);
    }

    private void touch(Instant now) {
        this.updatedAt = Objects.requireNonNull(now, "now");
    }

    private static void requireLength(String value, int max, String field) {
        if (value != null && value.length() > max) {
            throw new IllegalArgumentException(field + " is too long");
        }
    }

    /** @return the email address, {@code null} once deleted */
    public String email() {
        return email;
    }

    /** @return the username */
    public String username() {
        return username;
    }

    /** @return the display name, or {@code null} */
    public String displayName() {
        return displayName;
    }

    /** @return the bio, or {@code null} */
    public String bio() {
        return bio;
    }

    /** @return the avatar's storage key, or {@code null} */
    public String avatarKey() {
        return avatarKey;
    }

    /** @return the birth date; private to the owner */
    public LocalDate birthDate() {
        return birthDate;
    }

    /** @return the division */
    public Division division() {
        return division;
    }

    /** @return the height in centimetres, or {@code null}; private to the owner */
    public Integer heightCm() {
        return heightCm == null ? null : heightCm.intValue();
    }

    /** @return the unit preference */
    public UnitPreference unitPreference() {
        return unitPreference;
    }

    /** @return who can see the profile */
    public ProfileVisibility profileVisibility() {
        return profileVisibility;
    }

    /** @return whether age group and weight class are hidden from others */
    public boolean hideBodyStats() {
        return hideBodyStats;
    }

    /** @return whether lifts appear on leaderboards */
    public boolean showOnLeaderboards() {
        return showOnLeaderboards;
    }

    /** @return when the email was verified */
    public Instant emailVerifiedAt() {
        return emailVerifiedAt;
    }

    /** @return when the account was created */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return when the profile last changed */
    public Instant updatedAt() {
        return updatedAt;
    }

    /** @return when the account was deleted, or {@code null} */
    public Instant deletedAt() {
        return deletedAt;
    }

    /** @return when the account was banned, or {@code null} */
    public Instant bannedAt() {
        return bannedAt;
    }

    /** @return the moderator's note on the ban, or {@code null}; never shown to other users */
    public String banReason() {
        return banReason;
    }
}
