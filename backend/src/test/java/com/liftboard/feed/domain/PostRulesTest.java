package com.liftboard.feed.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.liftboard.common.id.Ids;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Rules for posts and comments that need no database. */
class PostRulesTest {

    private static final Instant NOW = Instant.parse("2026-11-27T12:00:00Z");
    private static final PostAudience EVERYONE = PostAudience.PUBLIC;
    private static final PostAudience FOLLOWERS = PostAudience.FOLLOWERS;
    private final UUID author = Ids.newId();

    @Test
    void aRecordPostKeepsItsLiftGymAndRanks() {
        UUID lift = Ids.newId();
        UUID gym = Ids.newId();

        Post post = Post.record(Ids.newId(), author, lift, gym, "Finally!", 4, 1, EVERYONE, NOW);

        assertThat(post.kind()).isEqualTo(PostKind.RECORD);
        assertThat(post.liftId()).contains(lift);
        assertThat(post.gymId()).contains(gym);
        assertThat(post.body()).contains("Finally!");
        assertThat(post.photoKey()).isEmpty();
        assertThat(post.userId()).isEqualTo(author);
        assertThat(post.createdAt()).isEqualTo(NOW);
    }

    @Test
    void aRecordPostNeedsALiftAndAGymButNotACaption() {
        assertThat(Post.record(Ids.newId(), author, Ids.newId(), Ids.newId(), null, null, null, EVERYONE, NOW).body()).isEmpty();
        assertThatThrownBy(() -> Post.record(Ids.newId(), author, null, Ids.newId(), null, 1, 1, EVERYONE, NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Post.record(Ids.newId(), author, Ids.newId(), null, null, 1, 1, EVERYONE, NOW))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void ranksStartAtOne() {
        assertThatThrownBy(() -> Post.record(Ids.newId(), author, Ids.newId(), Ids.newId(), null, 0, 1, EVERYONE, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Post.record(Ids.newId(), author, Ids.newId(), Ids.newId(), null, 1, -3, EVERYONE, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aTextPostNeedsABodyOrAPhoto() {
        assertThat(Post.text(Ids.newId(), author, "Leg day", null, null, FOLLOWERS, NOW).kind()).isEqualTo(PostKind.TEXT);
        assertThat(Post.text(Ids.newId(), author, null, "posts/x.jpg", null, FOLLOWERS, NOW).photoKey()).contains("posts/x.jpg");
        assertThatThrownBy(() -> Post.text(Ids.newId(), author, null, null, null, FOLLOWERS, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aPostForEveryoneNeedsAGymBecauseNearbyWorksByGym() {
        UUID gym = Ids.newId();
        Post nearby = Post.text(Ids.newId(), author, "Open gym tonight", null, gym, EVERYONE, NOW);
        assertThat(nearby.audience()).isEqualTo(PostAudience.PUBLIC);
        assertThat(nearby.gymId()).contains(gym);
        assertThat(Post.text(Ids.newId(), author, "Just mine", null, null, FOLLOWERS, NOW).audience())
                .isEqualTo(FOLLOWERS);
        assertThatThrownBy(() -> Post.text(Ids.newId(), author, "Lost", null, null, EVERYONE, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Post.text(Ids.newId(), author, "Who?", null, gym, null, NOW))
                .isInstanceOf(NullPointerException.class);
        assertThat(Post.record(Ids.newId(), author, Ids.newId(), gym, null, null, 1, FOLLOWERS, NOW)
                .audience()).isEqualTo(FOLLOWERS);
    }

    @Test
    void bodiesAreOneToAThousandCharacters() {
        assertThat(Post.checkBody("x".repeat(Post.MAX_BODY))).hasSize(1000);
        assertThat(Post.checkBody(null)).isNull();
        assertThatThrownBy(() -> Post.checkBody("x".repeat(Post.MAX_BODY + 1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Post.checkBody("")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void commentsAreOneToAThousandCharacters() {
        UUID post = Ids.newId();
        Comment comment = new Comment(Ids.newId(), post, author, "Strong!", NOW);
        assertThat(comment.postId()).isEqualTo(post);
        assertThat(comment.userId()).isEqualTo(author);
        assertThat(comment.body()).isEqualTo("Strong!");
        assertThat(comment.createdAt()).isEqualTo(NOW);
        assertThat(new Comment(Ids.newId(), post, author, "x".repeat(Comment.MAX_BODY), NOW).body()).hasSize(1000);
        assertThatThrownBy(() -> new Comment(Ids.newId(), post, author, "x".repeat(1001), NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Comment(Ids.newId(), post, author, "", NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Comment(Ids.newId(), post, author, null, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void eachTabHasItsOwnCursorKind() {
        assertThat(Arrays.stream(FeedTab.values()).map(FeedTab::cursorKind).distinct()).hasSize(FeedTab.values().length);
    }

    @Test
    void eventsAndRowsRequireTheirKeys() {
        assertThatThrownBy(() -> new PostEngagementChanged(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Suggestion(null, "a", null, null, 1)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new CommentRow(Ids.newId(), Ids.newId(), Ids.newId(), Ids.newId(), "a", null, null,
                null, NOW)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new FeedPost(Ids.newId(), PostKind.TEXT, Ids.newId(), null, null, null, "b", null,
                null, null, PostAudience.PUBLIC, null, 0, 0, false, NOW)).isInstanceOf(NullPointerException.class);
    }
}
