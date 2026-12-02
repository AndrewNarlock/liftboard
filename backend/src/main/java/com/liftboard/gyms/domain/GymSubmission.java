package com.liftboard.gyms.domain;

import com.liftboard.common.persistence.BaseEntity;
import com.liftboard.common.text.Text;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Something a user sent about gyms for a moderator to review: a missing gym, or a problem with a
 * gym on the map. Created through {@link #newGym} or {@link #report}, which enforce the shape the
 * database also checks.
 */
@Entity
@Table(name = "gym_submissions")
public class GymSubmission extends BaseEntity {

    /** Longest accepted note. */
    public static final int MAX_NOTE_LENGTH = 500;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, updatable = false)
    private SubmissionKind kind;

    @Column(name = "gym_id", updatable = false)
    private UUID gymId;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason", updatable = false)
    private ReportReason reason;

    @Column(name = "name", updatable = false)
    private String name;

    @Column(name = "address", updatable = false)
    private String address;

    @Column(name = "latitude", updatable = false)
    private Double latitude;

    @Column(name = "longitude", updatable = false)
    private Double longitude;

    @Column(name = "note", updatable = false)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private SubmissionStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    /** For JPA only. */
    protected GymSubmission() {
    }

    private GymSubmission(UUID id, UUID userId, SubmissionKind kind, String note, Instant now) {
        super(id);
        this.userId = Objects.requireNonNull(userId, "userId");
        this.kind = kind;
        this.note = checkNote(note);
        this.status = SubmissionStatus.PENDING;
        this.createdAt = Objects.requireNonNull(now, "now");
    }

    /**
     * A gym that is missing from the map.
     *
     * @param id the new id
     * @param userId who sent it
     * @param name the gym's name, 1 to {@link Gym#MAX_NAME_LENGTH} characters
     * @param address its address, or {@code null}
     * @param position where it is
     * @param note anything else the user wants a moderator to know, or {@code null}
     * @param now the current time
     * @return the submission, pending review
     * @throws IllegalArgumentException if a value is out of range
     */
    public static GymSubmission newGym(UUID id, UUID userId, String name, String address, GeoPoint position,
            String note, Instant now) {
        GymSubmission submission = new GymSubmission(id, userId, SubmissionKind.NEW_GYM, note, now);
        submission.name = Gym.checkName(name);
        submission.address = Gym.checkAddress(address);
        Objects.requireNonNull(position, "position");
        submission.latitude = position.latitude();
        submission.longitude = position.longitude();
        return submission;
    }

    /**
     * A problem with a gym on the map.
     *
     * @param id the new id
     * @param userId who sent it
     * @param gymId the gym
     * @param reason what is wrong
     * @param note details, or {@code null}
     * @param now the current time
     * @return the submission, pending review
     * @throws IllegalArgumentException if the note is too long
     */
    public static GymSubmission report(UUID id, UUID userId, UUID gymId, ReportReason reason, String note,
            Instant now) {
        GymSubmission submission = new GymSubmission(id, userId, SubmissionKind.REPORT, note, now);
        submission.gymId = Objects.requireNonNull(gymId, "gymId");
        submission.reason = Objects.requireNonNull(reason, "reason");
        return submission;
    }

    /**
     * Records a moderator's decision.
     *
     * @param approved {@code true} to approve, {@code false} to reject
     * @param now the current time
     * @throws IllegalStateException if it was already decided
     */
    public void decide(boolean approved, Instant now) {
        if (status != SubmissionStatus.PENDING) {
            throw new IllegalStateException("submission already " + status);
        }
        this.status = approved ? SubmissionStatus.APPROVED : SubmissionStatus.REJECTED;
        this.reviewedAt = Objects.requireNonNull(now, "now");
    }

    /** @return when a moderator decided, or empty while pending */
    public Optional<Instant> reviewedAt() {
        return Optional.ofNullable(reviewedAt);
    }

    /** @return who sent it */
    public UUID userId() {
        return userId;
    }

    /** @return a missing gym or a report */
    public SubmissionKind kind() {
        return kind;
    }

    /** @return the reported gym, for a report */
    public Optional<UUID> gymId() {
        return Optional.ofNullable(gymId);
    }

    /** @return what is wrong, for a report */
    public Optional<ReportReason> reason() {
        return Optional.ofNullable(reason);
    }

    /** @return the suggested gym's name, for a missing gym */
    public Optional<String> name() {
        return Optional.ofNullable(name);
    }

    /** @return the suggested gym's address, if given */
    public Optional<String> address() {
        return Optional.ofNullable(address);
    }

    /** @return the suggested gym's position, for a missing gym */
    public Optional<GeoPoint> position() {
        return latitude == null || longitude == null ? Optional.empty()
                : Optional.of(new GeoPoint(latitude, longitude));
    }

    /** @return the user's note, if any */
    public Optional<String> note() {
        return Optional.ofNullable(note);
    }

    /** @return where it is in review */
    public SubmissionStatus status() {
        return status;
    }

    /** @return when it was sent */
    public Instant createdAt() {
        return createdAt;
    }

    private static String checkNote(String note) {
        String cleaned = Text.multiLine(note);
        if (cleaned == null) {
            return null;
        }
        if (cleaned.length() > MAX_NOTE_LENGTH) {
            throw new IllegalArgumentException("note must be at most " + MAX_NOTE_LENGTH + " characters");
        }
        return cleaned;
    }
}
