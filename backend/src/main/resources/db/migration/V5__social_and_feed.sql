-- V5: follows, blocks, posts, likes and comments (Phase 4).
-- Design notes: docs/PLAN.md sections 4, 5.5, 6.4, 6.5 and 14; docs/adr/0012 and 0013.
-- Conventions are listed at the top of V2.

-- The follow graph (docs/PLAN.md section 14). Following is one way; two accepted follows in opposite
-- directions make two people friends, which is derived and never stored. Following a followers-only
-- profile starts PENDING until its owner accepts.
CREATE TABLE follows (
    follower_id uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    followee_id uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    status      text        NOT NULL,
    -- When the follow (or the request) was made. Lists are ordered by it.
    created_at  timestamptz NOT NULL,
    accepted_at timestamptz,

    PRIMARY KEY (follower_id, followee_id),
    CONSTRAINT follows_not_self CHECK (follower_id <> followee_id),
    CONSTRAINT follows_status CHECK (status IN ('PENDING', 'ACCEPTED')),
    CONSTRAINT follows_accepted_at CHECK ((status = 'ACCEPTED') = (accepted_at IS NOT NULL))
);

-- Follower lists and the request inbox.
CREATE INDEX follows_followee ON follows (followee_id, status, created_at DESC);
-- Following lists, friends and the Following feed.
CREATE INDEX follows_follower ON follows (follower_id, status, created_at DESC);

-- A declined request cannot be sent again for 30 days (docs/PLAN.md section 14.6). Rows older than
-- that are deleted by the nightly repair job.
CREATE TABLE follow_declines (
    follower_id uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    followee_id uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    declined_at timestamptz NOT NULL,

    PRIMARY KEY (follower_id, followee_id)
);

CREATE INDEX follow_declines_declined_at ON follow_declines (declined_at);
CREATE INDEX follow_declines_followee ON follow_declines (followee_id);

-- Blocks. Checked by every profile, list, feed, post and comment read; a blocked pair cannot see
-- each other anywhere except as names on gym boards (docs/adr/0012).
CREATE TABLE blocks (
    blocker_id uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    blocked_id uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at timestamptz NOT NULL,

    PRIMARY KEY (blocker_id, blocked_id),
    CONSTRAINT blocks_not_self CHECK (blocker_id <> blocked_id)
);

CREATE INDEX blocks_blocked ON blocks (blocked_id);

-- Follow counts, kept by the outbox (event follow.changed) and recounted nightly from follows to
-- repair any drift. Not mapped by the User entity, so a profile edit can never overwrite them.
ALTER TABLE users
    ADD COLUMN followers_count integer NOT NULL DEFAULT 0,
    ADD COLUMN following_count integer NOT NULL DEFAULT 0,
    ADD COLUMN friends_count   integer NOT NULL DEFAULT 0,
    ADD CONSTRAINT users_follow_counts CHECK (followers_count >= 0 AND following_count >= 0 AND friends_count >= 0);

-- People search by partial username or display name (docs/PLAN.md section 14.5).
CREATE INDEX users_username_trgm ON users USING gin (lower(username) gin_trgm_ops) WHERE deleted_at IS NULL;
CREATE INDEX users_display_name_trgm ON users USING gin (lower(display_name) gin_trgm_ops)
    WHERE deleted_at IS NULL AND display_name IS NOT NULL;

-- Posts (docs/PLAN.md section 5.5). A RECORD post is made from one of the author's lifts when they
-- choose to post it, and keeps the rank change at that moment (old_rank -> new_rank on the gym's
-- all-time board) so it reads the same later. A TEXT post has a body, a photo or both, and may name
-- a gym, which puts it on the Nearby tab. Deleting a lift deletes its record post.
CREATE TABLE posts (
    id            uuid        PRIMARY KEY,
    user_id       uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    kind          text        NOT NULL,
    lift_id       uuid        REFERENCES lifts (id) ON DELETE CASCADE,
    gym_id        uuid        REFERENCES gyms (id),
    body          text,
    photo_key     text,
    old_rank      integer,
    new_rank      integer,
    like_count    integer     NOT NULL DEFAULT 0,
    comment_count integer     NOT NULL DEFAULT 0,
    created_at    timestamptz NOT NULL,

    CONSTRAINT posts_kind CHECK (kind IN ('RECORD', 'TEXT')),
    CONSTRAINT posts_body_length CHECK (char_length(body) BETWEEN 1 AND 1000),
    CONSTRAINT posts_record_has_lift CHECK ((kind = 'RECORD') = (lift_id IS NOT NULL)),
    CONSTRAINT posts_record_has_gym CHECK (kind <> 'RECORD' OR gym_id IS NOT NULL),
    -- A record post's file would outlive its lift when the lift is deleted, so only text posts have photos.
    CONSTRAINT posts_record_no_photo CHECK (kind <> 'RECORD' OR photo_key IS NULL),
    CONSTRAINT posts_text_has_content CHECK (kind <> 'TEXT' OR body IS NOT NULL OR photo_key IS NOT NULL),
    CONSTRAINT posts_ranks CHECK ((old_rank IS NULL OR old_rank >= 1) AND (new_rank IS NULL OR new_rank >= 1)),
    CONSTRAINT posts_counts CHECK (like_count >= 0 AND comment_count >= 0),
    CONSTRAINT posts_one_per_lift UNIQUE (lift_id)
);

-- A profile's posts and the Following feed (one index probe per followed author, docs/adr/0013).
CREATE INDEX posts_user_recent ON posts (user_id, created_at DESC, id DESC);
-- The Nearby feed (one index probe per nearby gym).
CREATE INDEX posts_gym_recent ON posts (gym_id, created_at DESC, id DESC) WHERE gym_id IS NOT NULL;

-- Comments, one level deep. Deleting a post deletes its comments.
CREATE TABLE comments (
    id         uuid        PRIMARY KEY,
    post_id    uuid        NOT NULL REFERENCES posts (id) ON DELETE CASCADE,
    user_id    uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    body       text        NOT NULL,
    created_at timestamptz NOT NULL,

    CONSTRAINT comments_body_length CHECK (char_length(body) BETWEEN 1 AND 1000)
);

-- A post's comments, oldest first.
CREATE INDEX comments_post ON comments (post_id, created_at, id);
CREATE INDEX comments_user ON comments (user_id, created_at DESC);

-- Likes. The primary key makes a double like impossible. Deleting a post deletes its likes.
CREATE TABLE likes (
    post_id    uuid        NOT NULL REFERENCES posts (id) ON DELETE CASCADE,
    user_id    uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at timestamptz NOT NULL,

    PRIMARY KEY (post_id, user_id)
);

CREATE INDEX likes_user ON likes (user_id, created_at DESC);

-- Photo posts upload through the same pre-signed flow as avatars.
ALTER TABLE media_uploads DROP CONSTRAINT media_uploads_purpose;
ALTER TABLE media_uploads ADD CONSTRAINT media_uploads_purpose CHECK (purpose IN ('AVATAR', 'POST_PHOTO'));
