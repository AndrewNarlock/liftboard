package com.liftboard.gyms.service;

import com.liftboard.gyms.domain.GeoPoint;
import com.liftboard.gyms.domain.GymSource;
import com.liftboard.gyms.domain.GymStatus;
import com.liftboard.gyms.domain.GymSummary;
import com.liftboard.gyms.domain.SubmissionKind;
import com.liftboard.gyms.domain.SubmissionStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the gym services return. Plain values, so no entity ever reaches the API layer. */
public final class GymViews {

    private GymViews() {
    }

    /**
     * The gyms in a map area.
     *
     * @param gyms at most the configured map limit
     * @param truncated {@code true} if more gyms are in the area than were returned, so the app
     *     can ask the user to zoom in
     */
    public record GymArea(List<GymSummary> gyms, boolean truncated) {

        /** Copies the list. */
        public GymArea {
            gyms = List.copyOf(gyms);
        }
    }

    /**
     * One gym.
     *
     * @param id the gym
     * @param name its name
     * @param address its address, or {@code null}
     * @param position where it is
     * @param status whether it is open
     * @param source where the record came from
     */
    public record GymDetails(UUID id, String name, String address, GeoPoint position, GymStatus status,
            GymSource source) {
    }

    /**
     * A submission as its sender sees it.
     *
     * @param id the submission
     * @param kind a missing gym or a report
     * @param status where it is in review
     * @param createdAt when it was sent
     */
    public record SubmissionReceipt(UUID id, SubmissionKind kind, SubmissionStatus status, Instant createdAt) {
    }
}
