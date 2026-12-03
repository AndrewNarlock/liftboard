package com.liftboard.users.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.common.id.Ids;
import com.liftboard.common.outbox.OutboxWriter;
import com.liftboard.common.text.ContentFilter;
import com.liftboard.common.text.Text;
import com.liftboard.media.service.MediaUrls;
import com.liftboard.media.service.UploadService;
import com.liftboard.users.domain.AgePolicy;
import com.liftboard.users.domain.Audience;
import com.liftboard.users.domain.BodyWeightEntry;
import com.liftboard.users.domain.FollowChanged;
import com.liftboard.users.domain.ProfileVisibility;
import com.liftboard.users.domain.Relationship;
import com.liftboard.users.domain.User;
import com.liftboard.users.repository.BodyWeightRepository;
import com.liftboard.users.repository.SocialQueries;
import com.liftboard.users.repository.UserRepository;
import com.liftboard.users.service.ProfileViews.ActivityAccess;
import com.liftboard.users.service.ProfileViews.BodyWeight;
import com.liftboard.users.service.ProfileViews.LifterFacts;
import com.liftboard.users.service.ProfileViews.MyProfile;
import com.liftboard.users.service.ProfileViews.ProfileChanges;
import com.liftboard.users.service.ProfileViews.PublicProfile;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reading and editing profiles. Every method that changes data acts only on the caller's own
 * account: the user id always comes from the access token, never from the request.
 */
@Service
public class ProfileService {

    /** How far in the future a body-weight time may be, to allow for clock differences. */
    static final Duration CLOCK_SKEW = Duration.ofMinutes(5);
    /** How far back a body-weight measurement may be entered. */
    static final Duration MAX_BACKDATE = Duration.ofDays(365);
    /** Links allowed in a display name before it counts as spam. */
    static final int MAX_DISPLAY_NAME_LINKS = 0;
    /** Links allowed in a bio before it counts as spam. */
    static final int MAX_BIO_LINKS = 1;

    private final UserRepository users;
    private final BodyWeightRepository bodyWeights;
    private final SocialQueries social;
    private final UploadService uploads;
    private final MediaUrls mediaUrls;
    private final OutboxWriter outbox;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param users user records
     * @param bodyWeights body-weight history
     * @param social follows, blocks and counts
     * @param uploads finishes avatar uploads
     * @param mediaUrls signs avatar URLs
     * @param outbox announces accepted follow requests, so counts are recounted
     * @param clock the application clock
     */
    public ProfileService(UserRepository users, BodyWeightRepository bodyWeights, SocialQueries social,
            UploadService uploads, MediaUrls mediaUrls, OutboxWriter outbox, Clock clock) {
        this.users = users;
        this.bodyWeights = bodyWeights;
        this.social = social;
        this.uploads = uploads;
        this.mediaUrls = mediaUrls;
        this.outbox = outbox;
        this.clock = clock;
    }

    /**
     * Returns the caller's own profile, including private fields.
     *
     * @param userId the caller
     * @return the full profile
     * @throws ApiException {@code UNAUTHENTICATED} if the account no longer exists
     */
    @Transactional(readOnly = true)
    public MyProfile me(UUID userId) {
        return toMyProfile(requireLive(userId));
    }

    /**
     * Applies changes to the caller's profile.
     *
     * @param userId the caller
     * @param changes the fields to change; {@code null} fields stay as they are
     * @return the updated profile
     * @throws ApiException {@code VALIDATION_FAILED} if a value is not acceptable
     */
    @Transactional
    public MyProfile update(UUID userId, ProfileChanges changes) {
        User user = requireLive(userId);
        Instant now = clock.instant();
        List<FieldViolation> problems = new ArrayList<>();
        if (changes.birthDate() != null) {
            AgePolicy.problemWith(changes.birthDate(), LocalDate.now(clock.withZone(ZoneOffset.UTC)))
                    .ifPresent(p -> problems.add(new FieldViolation("birthDate", p)));
        }
        String displayName = changes.displayName() == null ? null : Text.singleLine(changes.displayName());
        if (displayName != null && displayName.length() > User.MAX_DISPLAY_NAME) {
            problems.add(new FieldViolation("displayName", "must be at most " + User.MAX_DISPLAY_NAME + " characters"));
        }
        ContentFilter.standard().check(displayName, MAX_DISPLAY_NAME_LINKS)
                .ifPresent(p -> problems.add(new FieldViolation("displayName", p.message())));
        String bio = changes.bio() == null ? null : Text.multiLine(changes.bio());
        if (bio != null && bio.length() > User.MAX_BIO) {
            problems.add(new FieldViolation("bio", "must be at most " + User.MAX_BIO + " characters"));
        }
        ContentFilter.standard().check(bio, MAX_BIO_LINKS)
                .ifPresent(p -> problems.add(new FieldViolation("bio", p.message())));
        if (!problems.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "One or more fields are invalid.", problems, null);
        }

        if (changes.displayName() != null) {
            user.changeDisplayName(displayName, now);
        }
        if (changes.bio() != null) {
            user.changeBio(bio, now);
        }
        if (changes.birthDate() != null) {
            user.changeBirthDate(changes.birthDate(), now);
        }
        if (changes.division() != null) {
            user.changeDivision(changes.division(), now);
        }
        if (changes.heightCm() != null) {
            user.changeHeight(changes.heightCm(), now);
        }
        if (changes.unitPreference() != null) {
            user.changeUnitPreference(changes.unitPreference(), now);
        }
        if (changes.profileVisibility() != null) {
            boolean becomesPublic = user.profileVisibility() == ProfileVisibility.FOLLOWERS
                    && changes.profileVisibility() == ProfileVisibility.PUBLIC;
            user.changeProfileVisibility(changes.profileVisibility(), now);
            if (becomesPublic) {
                // Nobody needs permission to follow a public profile, so waiting requests go through.
                for (UUID follower : social.acceptAllRequests(userId, now)) {
                    outbox.append(FollowChanged.EVENT_TYPE, new FollowChanged(follower, userId));
                }
            }
        }
        if (changes.hideBodyStats() != null) {
            user.changeHideBodyStats(changes.hideBodyStats(), now);
        }
        if (changes.showOnLeaderboards() != null) {
            user.changeShowOnLeaderboards(changes.showOnLeaderboards(), now);
        }
        return toMyProfile(users.saveAndFlush(user));
    }

    /**
     * Returns the profile another signed-in user may see (docs/PLAN.md section 14).
     *
     * @param viewerId the caller
     * @param username whose profile, ignoring case
     * @return the profile; limited to name, avatar and counts when it is private to the viewer
     * @throws ApiException {@code NOT_FOUND} if there is no live account with that username, or
     *     either person blocked the other (the two cases look the same)
     */
    @Transactional(readOnly = true)
    public PublicProfile publicProfile(UUID viewerId, String username) {
        User user = liveByUsername(username);
        boolean self = user.id().equals(viewerId);
        Relationship relationship = self ? Relationship.NONE : social.relationship(viewerId, user.id());
        if (!Audience.canSeeProfile(self, relationship)) {
            throw noSuchUser();
        }
        boolean isPrivate = !Audience.canSeeActivity(self, user.profileVisibility(), relationship);
        return new PublicProfile(user.username(), user.displayName(), mediaUrls.signedUrl(user.avatarKey()),
                isPrivate ? null : user.bio(), isPrivate ? null : user.division(), isPrivate, self, user.createdAt(),
                social.counts(user.id()), relationship);
    }

    /**
     * Returns the private facts that place a user's lifts in brackets, for server-side use.
     *
     * @param userId the user
     * @return division, birth date and latest body weight
     * @throws ApiException {@code UNAUTHENTICATED} if the account no longer exists
     */
    @Transactional(readOnly = true)
    public LifterFacts lifterFacts(UUID userId) {
        User user = requireLive(userId);
        Optional<BodyWeightEntry> latest = bodyWeights.findFirstByUserIdOrderByRecordedAtDesc(userId);
        return new LifterFacts(user.division(), user.birthDate(), latest.map(BodyWeightEntry::weightKg).orElse(null),
                latest.map(BodyWeightEntry::recordedAt).orElse(null));
    }

    /**
     * Returns whether a user may make posts for everyone (see {@link Audience#canPostForEveryone}).
     *
     * @param userId the user
     * @return {@code true} if their profile is public
     * @throws ApiException {@code UNAUTHENTICATED} if the account no longer exists
     */
    @Transactional(readOnly = true)
    public boolean canPostForEveryone(UUID userId) {
        return Audience.canPostForEveryone(requireLive(userId).profileVisibility());
    }

    /**
     * Decides whether a viewer may see a user's lifts, stats, posts and follower lists: the owner
     * always; others when the profile is public or they are an accepted follower (see {@link Audience}).
     *
     * @param viewerId the caller
     * @param username whose activity, ignoring case
     * @return the owner and whether the viewer may see their activity
     * @throws ApiException {@code NOT_FOUND} if there is no live account with that username, or
     *     either person blocked the other
     */
    @Transactional(readOnly = true)
    public ActivityAccess activityAccess(UUID viewerId, String username) {
        User user = liveByUsername(username);
        boolean self = user.id().equals(viewerId);
        Relationship relationship = self ? Relationship.NONE : social.relationship(viewerId, user.id());
        if (!Audience.canSeeProfile(self, relationship)) {
            throw noSuchUser();
        }
        boolean visible = Audience.canSeeActivity(self, user.profileVisibility(), relationship);
        return new ActivityAccess(user.id(), user.username(), visible, self);
    }

    /**
     * Loads a live account by username.
     *
     * @param username the username, ignoring case
     * @return the user
     * @throws ApiException {@code NOT_FOUND} if there is none
     */
    User liveByUsername(String username) {
        return users.findLiveByUsername(username).orElseThrow(ProfileService::noSuchUser);
    }

    static ApiException noSuchUser() {
        return new ApiException(ErrorCode.NOT_FOUND, "No such user.");
    }

    /**
     * Sets the caller's avatar from a finished upload. The previous avatar file is deleted after the
     * change commits.
     *
     * @param userId the caller
     * @param uploadId an upload the caller requested with purpose {@code AVATAR}
     * @return the updated profile
     * @throws ApiException {@code NOT_FOUND} if the upload is not the caller's pending avatar
     *     upload; {@code VALIDATION_FAILED} if the file is missing or not an acceptable image;
     *     {@code FORBIDDEN} while profile pictures are switched off
     */
    // A rejected upload is marked rejected even though the request fails, so it cannot be retried.
    @Transactional(noRollbackFor = ApiException.class)
    public MyProfile setAvatar(UUID userId, UUID uploadId) {
        User user = requireLive(userId);
        String newKey = uploads.finishAvatar(userId, uploadId);
        String oldKey = user.avatarKey();
        user.changeAvatar(newKey, clock.instant());
        uploads.deleteMediaAfterCommit(oldKey);
        return toMyProfile(users.saveAndFlush(user));
    }

    /**
     * Removes the caller's avatar.
     *
     * @param userId the caller
     * @return the updated profile
     */
    @Transactional
    public MyProfile removeAvatar(UUID userId) {
        User user = requireLive(userId);
        String oldKey = user.avatarKey();
        if (oldKey != null) {
            user.changeAvatar(null, clock.instant());
            uploads.deleteMediaAfterCommit(oldKey);
        }
        return toMyProfile(users.saveAndFlush(user));
    }

    /**
     * Records the caller's body weight.
     *
     * @param userId the caller
     * @param weightKg kilograms, 25 to 350, at most 2 decimals
     * @param recordedAt when it was measured, or {@code null} for now; not in the future and not
     *     more than a year ago
     * @return the saved measurement
     * @throws ApiException {@code VALIDATION_FAILED} if a value is out of range
     */
    @Transactional
    public BodyWeight recordBodyWeight(UUID userId, BigDecimal weightKg, Instant recordedAt) {
        requireLive(userId);
        Instant now = clock.instant();
        Instant when = recordedAt == null ? now : recordedAt;
        List<FieldViolation> problems = new ArrayList<>();
        if (weightKg == null || weightKg.compareTo(BodyWeightEntry.MIN_KG) < 0
                || weightKg.compareTo(BodyWeightEntry.MAX_KG) > 0) {
            problems.add(new FieldViolation("weightKg", "must be between 25 and 350 kg"));
        } else if (weightKg.stripTrailingZeros().scale() > 2) {
            problems.add(new FieldViolation("weightKg", "must have at most 2 decimals"));
        }
        if (when.isAfter(now.plus(CLOCK_SKEW))) {
            problems.add(new FieldViolation("recordedAt", "must not be in the future"));
        } else if (when.isBefore(now.minus(MAX_BACKDATE))) {
            problems.add(new FieldViolation("recordedAt", "must be within the last year"));
        }
        if (!problems.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "One or more fields are invalid.", problems, null);
        }
        BodyWeightEntry entry = bodyWeights.save(new BodyWeightEntry(Ids.newId(clock), userId, weightKg, when, now));
        return new BodyWeight(entry.weightKg(), entry.recordedAt());
    }

    /**
     * Loads a live account or fails as unauthenticated, so a client holding a token for a deleted
     * account is told to sign in again.
     *
     * @param userId the caller
     * @return the user
     */
    User requireLive(UUID userId) {
        return users.findById(userId).filter(u -> !u.isDeleted())
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED));
    }

    MyProfile toMyProfile(User user) {
        Optional<BodyWeightEntry> latest = bodyWeights.findFirstByUserIdOrderByRecordedAtDesc(user.id());
        return new MyProfile(user.id(), user.email(), user.username(), user.displayName(), user.bio(),
                mediaUrls.signedUrl(user.avatarKey()), user.birthDate(), user.division(), user.heightCm(),
                latest.map(BodyWeightEntry::weightKg).orElse(null),
                latest.map(BodyWeightEntry::recordedAt).orElse(null),
                user.unitPreference(), user.profileVisibility(), user.hideBodyStats(), user.showOnLeaderboards(),
                user.createdAt(), social.counts(user.id()), social.requestCount(user.id()));
    }
}
