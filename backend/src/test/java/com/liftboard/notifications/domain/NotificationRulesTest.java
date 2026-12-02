package com.liftboard.notifications.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.liftboard.notifications.domain.PushMessages.PendingItem;
import com.liftboard.notifications.domain.PushMessages.PushMessage;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** Notification building blocks and the push batching text (docs/adr/0017). */
class NotificationRulesTest {

    private static final UUID SAM = UUID.randomUUID();
    private static final UUID ALEX = UUID.randomUUID();
    private static final UUID POST = UUID.randomUUID();

    private static PendingItem item(NotificationType type, String actor) {
        return new PendingItem(UUID.randomUUID(), type, actor, POST, null, null, null, null);
    }

    @Nested
    class Building {

        @Test
        void nobodyIsNotifiedOfTheirOwnAction() {
            assertThatThrownBy(() -> NewNotification.like(SAM, SAM, POST)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void eachTypeFillsWhatItNeeds() {
            NewNotification like = NewNotification.like(SAM, ALEX, POST);
            assertThat(like.recipientId()).isEqualTo(ALEX);
            assertThat(like.actorId()).isEqualTo(SAM);
            assertThat(like.postId()).isEqualTo(POST);
            assertThat(like.dedupKey()).isEqualTo(NewNotification.likeKey(SAM, POST));

            UUID comment = UUID.randomUUID();
            assertThat(NewNotification.comment(SAM, ALEX, POST, comment).commentId()).isEqualTo(comment);

            assertThat(NewNotification.newFollower(SAM, ALEX).dedupKey())
                    .isEqualTo(NewNotification.followKey(NotificationType.NEW_FOLLOWER, SAM, ALEX));
            assertThat(NewNotification.followRequest(SAM, ALEX).recipientId()).isEqualTo(ALEX);
            NewNotification accepted = NewNotification.followAccepted(ALEX, SAM);
            assertThat(accepted.recipientId()).isEqualTo(SAM);
            assertThat(accepted.actorId()).isEqualTo(ALEX);

            UUID gym = UUID.randomUUID();
            UUID lift = UUID.randomUUID();
            NewNotification passed = NewNotification.passedOnBoard(SAM, ALEX, gym, "SQUAT", lift);
            assertThat(passed.gymId()).isEqualTo(gym);
            assertThat(passed.liftType()).isEqualTo("SQUAT");
            // The same lift never tells the same person twice.
            assertThat(passed.dedupKey()).isEqualTo(NewNotification.passedOnBoard(SAM, ALEX, gym, "SQUAT", lift).dedupKey());

            NewNotification removed = NewNotification.contentRemoved(ALEX, ContentKind.COMMENT);
            assertThat(removed.actorId()).isNull();
            assertThat(removed.dedupKey()).isNull();
            assertThat(removed.contentKind()).isEqualTo(ContentKind.COMMENT);
        }

        @Test
        void onlyModerationNoticesCannotBeSwitchedOff() {
            for (NotificationType type : NotificationType.values()) {
                assertThat(type.switchable()).as(type.name()).isEqualTo(type != NotificationType.CONTENT_REMOVED);
            }
        }
    }

    @Nested
    class Pushes {

        @Test
        void oneNotificationIsOneSentence() {
            PushMessage message = PushMessages.compose(List.of(item(NotificationType.NEW_FOLLOWER, "Sam")));
            assertThat(message.title()).isEqualTo(PushMessages.TITLE);
            assertThat(message.body()).isEqualTo("Sam started following you");
            assertThat(message.count()).isEqualTo(1);
        }

        @Test
        void likesOnOnePostGroupByPerson() {
            PushMessage message = PushMessages.compose(List.of(item(NotificationType.LIKE, "Sam"),
                    item(NotificationType.LIKE, "Alex"), item(NotificationType.LIKE, "Kim"), item(NotificationType.LIKE, "Lee")));
            assertThat(message.body()).isEqualTo("Sam and 3 others liked your post");
            assertThat(message.count()).isEqualTo(4);
            assertThat(PushMessages.compose(List.of(item(NotificationType.LIKE, "Sam"), item(NotificationType.LIKE, "Alex")))
                    .body()).isEqualTo("Sam and 1 other liked your post");
            assertThat(PushMessages.compose(List.of(item(NotificationType.LIKE, "Sam"), item(NotificationType.LIKE, "Sam")))
                    .body()).isEqualTo("Sam liked your post");
        }

        @Test
        void mixedNotificationsShowTheNewestAndACount() {
            PushMessage message = PushMessages.compose(List.of(item(NotificationType.COMMENT, "Sam"),
                    item(NotificationType.LIKE, "Alex"), item(NotificationType.NEW_FOLLOWER, "Kim")));
            assertThat(message.body()).isEqualTo("Sam commented on your post (and 2 more)");
        }

        @Test
        void describesEveryType() {
            assertThat(PushMessages.describe(item(NotificationType.LIKE, "Sam"))).isEqualTo("Sam liked your post");
            assertThat(PushMessages.describe(new PendingItem(UUID.randomUUID(), NotificationType.COMMENT, "Sam", POST,
                    "Huge  lift\nwell done", null, null, null))).isEqualTo("Sam commented: Huge lift well done");
            assertThat(PushMessages.describe(item(NotificationType.FOLLOW_REQUEST, "Sam"))).isEqualTo("Sam asked to follow you");
            assertThat(PushMessages.describe(item(NotificationType.FOLLOW_ACCEPTED, "Sam")))
                    .isEqualTo("Sam accepted your follow request");
            assertThat(PushMessages.describe(new PendingItem(UUID.randomUUID(), NotificationType.PASSED_ON_BOARD, "Sam",
                    null, null, "Iron Gym", "BENCH", null))).isEqualTo("Sam passed you on the bench press board at Iron Gym");
            assertThat(PushMessages.describe(new PendingItem(UUID.randomUUID(), NotificationType.PASSED_ON_BOARD, null,
                    null, null, null, null, null))).isEqualTo("Someone passed you on the lift board");
            assertThat(PushMessages.describe(new PendingItem(UUID.randomUUID(), NotificationType.CONTENT_REMOVED, null,
                    null, null, null, null, ContentKind.LIFT)))
                    .isEqualTo("Your lift was removed for breaking the community rules");
            assertThat(PushMessages.describe(new PendingItem(UUID.randomUUID(), NotificationType.CONTENT_REMOVED, null,
                    null, null, null, null, ContentKind.PROFILE))).contains("profile name, bio and photo");
        }

        @Test
        void longCommentsAreShortened() {
            String text = "x".repeat(200);
            String body = PushMessages.describe(new PendingItem(UUID.randomUUID(), NotificationType.COMMENT, "Sam", POST,
                    text, null, null, null));
            assertThat(body).endsWith("…").hasSizeLessThan(100);
        }

        @Test
        void anEmptyBatchIsAMistake() {
            assertThatThrownBy(() -> PushMessages.compose(List.of())).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
