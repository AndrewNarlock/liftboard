package com.liftboard.progress.service;

import com.liftboard.common.outbox.OutboxHandler;
import com.liftboard.common.outbox.OutboxWriter;
import com.liftboard.feed.domain.PostCreated;
import com.liftboard.feed.domain.PostEngagementChanged;
import com.liftboard.leaderboard.domain.BoardImproved;
import com.liftboard.lifts.domain.LiftChanged;
import com.liftboard.lifts.domain.LiftRemoved;
import com.liftboard.progress.domain.Achievement.Scope;
import com.liftboard.progress.domain.BoardMove;
import com.liftboard.progress.domain.ProgressCheck;
import com.liftboard.progress.repository.ProgressQueries;
import com.liftboard.progress.service.ProgressEngine.Check;
import com.liftboard.users.domain.FollowChanged;
import java.util.EnumSet;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * The outbox handlers that keep progress up to date (docs/adr/0021).
 *
 * <p>Events other features also handle ({@code lift.changed}, {@code follow.changed},
 * {@code post.engagement.changed}) only write a {@link ProgressCheck}, so the real work runs in its
 * own transaction: a fault in progress never rolls back a leaderboard or a count. Events only this
 * feature reads run the engine straight away.
 */
public final class ProgressHandlers {

    private static final List<Scope> AFTER_LIFTS = List.of(Scope.LIFTS, Scope.BOARDS, Scope.ACCOUNT);
    private static final List<Scope> AFTER_SOCIAL = List.of(Scope.SOCIAL, Scope.ACCOUNT);

    private ProgressHandlers() {
    }

    /** Runs a {@link ProgressCheck}. */
    @Component
    public static class CheckHandler implements OutboxHandler<ProgressCheck> {

        private final ProgressEngine engine;

        /**
         * Creates the handler.
         *
         * @param engine does the work
         */
        public CheckHandler(ProgressEngine engine) {
            this.engine = engine;
        }

        @Override
        public String eventType() {
            return ProgressCheck.EVENT_TYPE;
        }

        @Override
        public Class<ProgressCheck> payloadType() {
            return ProgressCheck.class;
        }

        @Override
        public void handle(ProgressCheck payload) {
            engine.run(payload.userId(), Check.of(payload.scopes().isEmpty()
                    ? EnumSet.noneOf(Scope.class) : EnumSet.copyOf(payload.scopes())));
        }
    }

    /** A lift was logged, deleted or moved between boards: re-check lifts, boards and the account. */
    @Component
    public static class LiftChangedHandler implements OutboxHandler<LiftChanged> {

        private final OutboxWriter outbox;

        /**
         * Creates the handler.
         *
         * @param outbox writes the check
         */
        public LiftChangedHandler(OutboxWriter outbox) {
            this.outbox = outbox;
        }

        @Override
        public String eventType() {
            return LiftChanged.EVENT_TYPE;
        }

        @Override
        public Class<LiftChanged> payloadType() {
            return LiftChanged.class;
        }

        @Override
        public void handle(LiftChanged payload) {
            outbox.append(ProgressCheck.EVENT_TYPE, new ProgressCheck(payload.userId(), AFTER_LIFTS));
        }
    }

    /** A follow changed: re-check both people's social achievements. */
    @Component
    public static class FollowChangedHandler implements OutboxHandler<FollowChanged> {

        private final OutboxWriter outbox;

        /**
         * Creates the handler.
         *
         * @param outbox writes the checks
         */
        public FollowChangedHandler(OutboxWriter outbox) {
            this.outbox = outbox;
        }

        @Override
        public String eventType() {
            return FollowChanged.EVENT_TYPE;
        }

        @Override
        public Class<FollowChanged> payloadType() {
            return FollowChanged.class;
        }

        @Override
        public void handle(FollowChanged payload) {
            outbox.append(ProgressCheck.EVENT_TYPE, new ProgressCheck(payload.followerId(), AFTER_SOCIAL));
            outbox.append(ProgressCheck.EVENT_TYPE, new ProgressCheck(payload.followeeId(), AFTER_SOCIAL));
        }
    }

    /** A post's likes or comments changed: re-check its author's social achievements. */
    @Component
    public static class EngagementHandler implements OutboxHandler<PostEngagementChanged> {

        private final ProgressQueries queries;
        private final OutboxWriter outbox;

        /**
         * Creates the handler.
         *
         * @param queries finds the post's author
         * @param outbox writes the check
         */
        public EngagementHandler(ProgressQueries queries, OutboxWriter outbox) {
            this.queries = queries;
            this.outbox = outbox;
        }

        @Override
        public String eventType() {
            return PostEngagementChanged.EVENT_TYPE;
        }

        @Override
        public Class<PostEngagementChanged> payloadType() {
            return PostEngagementChanged.class;
        }

        @Override
        public void handle(PostEngagementChanged payload) {
            queries.postAuthor(payload.postId()).ifPresent(author ->
                    outbox.append(ProgressCheck.EVENT_TYPE, new ProgressCheck(author, AFTER_SOCIAL)));
        }
    }

    /** Someone wrote a post. */
    @Component
    public static class PostCreatedHandler implements OutboxHandler<PostCreated> {

        private final ProgressEngine engine;

        /**
         * Creates the handler.
         *
         * @param engine does the work
         */
        public PostCreatedHandler(ProgressEngine engine) {
            this.engine = engine;
        }

        @Override
        public String eventType() {
            return PostCreated.EVENT_TYPE;
        }

        @Override
        public Class<PostCreated> payloadType() {
            return PostCreated.class;
        }

        @Override
        public void handle(PostCreated payload) {
            engine.run(payload.userId(), Check.of(EnumSet.copyOf(AFTER_SOCIAL)));
        }
    }

    /** A lifter's best on a board improved: pay pass and first-place XP and check board achievements. */
    @Component
    public static class BoardImprovedHandler implements OutboxHandler<BoardImproved> {

        private final ProgressEngine engine;

        /**
         * Creates the handler.
         *
         * @param engine does the work
         */
        public BoardImprovedHandler(ProgressEngine engine) {
            this.engine = engine;
        }

        @Override
        public String eventType() {
            return BoardImproved.EVENT_TYPE;
        }

        @Override
        public Class<BoardImproved> payloadType() {
            return BoardImproved.class;
        }

        @Override
        public void handle(BoardImproved payload) {
            BoardMove move = new BoardMove(payload.liftId(), payload.gymId(), payload.liftType(), payload.tier(),
                    payload.passed(), payload.rank());
            engine.run(payload.userId(), new Check(EnumSet.of(Scope.BOARDS), move, null, false, false));
        }
    }

    /**
     * A moderator removed a lift: take back the achievements it unlocked. Everything is re-checked
     * quietly afterwards, so achievements other lifts still earn come back without a new notice.
     */
    @Component
    public static class LiftRemovedHandler implements OutboxHandler<LiftRemoved> {

        private final ProgressEngine engine;

        /**
         * Creates the handler.
         *
         * @param engine does the work
         */
        public LiftRemovedHandler(ProgressEngine engine) {
            this.engine = engine;
        }

        @Override
        public String eventType() {
            return LiftRemoved.EVENT_TYPE;
        }

        @Override
        public Class<LiftRemoved> payloadType() {
            return LiftRemoved.class;
        }

        @Override
        public void handle(LiftRemoved payload) {
            engine.run(payload.userId(), new Check(EnumSet.allOf(Scope.class), null, payload.liftId(), true, false));
        }
    }
}
