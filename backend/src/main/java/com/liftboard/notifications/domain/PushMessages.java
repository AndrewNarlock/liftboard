package com.liftboard.notifications.domain;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Turns a person's waiting notifications into one push (docs/adr/0017). Batching is what keeps
 * pushes to a few a day: everything that arrived since the last push is grouped into one message,
 * such as "Sam and 3 others liked your post".
 */
public final class PushMessages {

    /** The push's title. */
    public static final String TITLE = "LiftBoard";
    /** Longest comment preview in a push. */
    static final int MAX_PREVIEW = 80;

    private PushMessages() {
    }

    /**
     * Writes the push for a batch.
     *
     * @param items the waiting notifications, newest first; at least one
     * @return the message
     * @throws IllegalArgumentException if {@code items} is empty
     */
    public static PushMessage compose(List<PendingItem> items) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("a push needs at least one notification");
        }
        PendingItem first = items.getFirst();
        if (items.size() == 1) {
            return new PushMessage(TITLE, describe(first), items.size());
        }
        boolean sameLikes = items.stream().allMatch(i -> i.type() == NotificationType.LIKE
                && Objects.equals(i.postId(), first.postId()));
        if (sameLikes) {
            long others = items.stream().map(PendingItem::actorName).distinct().count() - 1;
            String body = others == 0 ? first.actorName() + " liked your post"
                    : first.actorName() + " and " + others + (others == 1 ? " other" : " others") + " liked your post";
            return new PushMessage(TITLE, body, items.size());
        }
        int more = items.size() - 1;
        return new PushMessage(TITLE, describe(first) + " (and " + more + " more)", items.size());
    }

    /**
     * Writes one notification as a sentence.
     *
     * @param item the notification
     * @return for example {@code Sam liked your post}
     */
    public static String describe(PendingItem item) {
        String actor = item.actorName() == null ? "Someone" : item.actorName();
        return switch (item.type()) {
            case LIKE -> actor + " liked your post";
            case COMMENT -> item.commentPreview() == null ? actor + " commented on your post"
                    : actor + " commented: " + preview(item.commentPreview());
            case NEW_FOLLOWER -> actor + " started following you";
            case FOLLOW_REQUEST -> actor + " asked to follow you";
            case FOLLOW_ACCEPTED -> actor + " accepted your follow request";
            case PASSED_ON_BOARD -> actor + " passed you on the " + liftName(item.liftType()) + " board"
                    + (item.gymName() == null ? "" : " at " + item.gymName());
            case CONTENT_REMOVED -> "Your " + contentName(item.contentKind())
                    + " was removed for breaking the community rules";
            case ACHIEVEMENT -> "You earned the " + (item.achievementName() == null ? "new" : item.achievementName())
                    + " badge";
        };
    }

    private static String preview(String text) {
        String oneLine = text.replaceAll("\\s+", " ").strip();
        return oneLine.length() <= MAX_PREVIEW ? oneLine : oneLine.substring(0, MAX_PREVIEW - 1) + "…";
    }

    private static String liftName(String liftType) {
        if (liftType == null) {
            return "lift";
        }
        return switch (liftType) {
            case "SQUAT" -> "squat";
            case "BENCH" -> "bench press";
            case "DEADLIFT" -> "deadlift";
            default -> liftType.toLowerCase(Locale.ROOT);
        };
    }

    private static String contentName(ContentKind kind) {
        if (kind == null) {
            return "post";
        }
        return switch (kind) {
            case POST -> "post";
            case COMMENT -> "comment";
            case LIFT -> "lift";
            case PROFILE -> "profile name, bio and photo";
        };
    }

    /**
     * One waiting notification, with the names a push shows.
     *
     * @param id the notification
     * @param type what it is about
     * @param actorName the actor's display name or username, or {@code null}
     * @param postId the post, or {@code null}
     * @param commentPreview the comment's text, or {@code null}
     * @param gymName the gym's name, or {@code null}
     * @param liftType the lift, or {@code null}
     * @param contentKind what was removed, or {@code null}
     * @param achievementName the badge's name, or {@code null}
     */
    public record PendingItem(UUID id, NotificationType type, String actorName, UUID postId, String commentPreview,
            String gymName, String liftType, ContentKind contentKind, String achievementName) {

        /** Checks the required values. */
        public PendingItem {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(type, "type");
        }

        /**
         * Creates an item that is not about an achievement.
         *
         * @param id the notification
         * @param type what it is about
         * @param actorName the actor's name, or {@code null}
         * @param postId the post, or {@code null}
         * @param commentPreview the comment's text, or {@code null}
         * @param gymName the gym's name, or {@code null}
         * @param liftType the lift, or {@code null}
         * @param contentKind what was removed, or {@code null}
         */
        public PendingItem(UUID id, NotificationType type, String actorName, UUID postId, String commentPreview,
                String gymName, String liftType, ContentKind contentKind) {
            this(id, type, actorName, postId, commentPreview, gymName, liftType, contentKind, null);
        }
    }

    /**
     * A push to send.
     *
     * @param title the title
     * @param body the text
     * @param count how many notifications it stands for
     */
    public record PushMessage(String title, String body, int count) {
    }
}
