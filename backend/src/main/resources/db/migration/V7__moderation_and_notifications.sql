-- V7: moderation and notifications (Phase 5).
-- Design notes: docs/PLAN.md sections 5.3, 5.6, 7 and 14.7; docs/adr/0015, 0016 and 0017.
-- Conventions are listed at the top of V2.

-- Bans. A banned account cannot sign in, its sessions are revoked, and its profile, posts, comments
-- and board rows are hidden from everyone. Nothing is deleted, so lifting the ban restores it all.
-- ban_reason is the moderator's note; it is never shown to other users.
ALTER TABLE users
    ADD COLUMN banned_at  timestamptz,
    ADD COLUMN ban_reason text,
    ADD CONSTRAINT users_ban_reason_length CHECK (char_length(ban_reason) <= 500),
    ADD CONSTRAINT users_ban_reason_only_when_banned CHECK (banned_at IS NOT NULL OR ban_reason IS NULL);

CREATE INDEX users_banned ON users (banned_at) WHERE banned_at IS NOT NULL;

ALTER TABLE refresh_tokens DROP CONSTRAINT refresh_tokens_revoke_reason;
ALTER TABLE refresh_tokens ADD CONSTRAINT refresh_tokens_revoke_reason CHECK (
    revoke_reason IN ('LOGOUT', 'LOGOUT_ALL', 'REUSE', 'PASSWORD_RESET', 'ACCOUNT_DELETED', 'BANNED'));

-- Moderators and admins (docs/adr/0016). A staff member signs in to the admin page with their
-- account's password plus a TOTP code. The TOTP secret is stored encrypted (AES-GCM with a key
-- derived from the server's HMAC key), so a database leak alone does not reveal it. last_totp_step
-- stops a code from being used twice.
CREATE TABLE staff_members (
    user_id        uuid        PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    role           text        NOT NULL,
    totp_secret    bytea       NOT NULL,
    last_totp_step bigint,
    created_at     timestamptz NOT NULL,
    updated_at     timestamptz NOT NULL,

    CONSTRAINT staff_members_role CHECK (role IN ('MODERATOR', 'ADMIN')),
    CONSTRAINT staff_members_secret_length CHECK (octet_length(totp_secret) BETWEEN 28 AND 128)
);

-- Hidden posts and comments. REPORTS: hidden automatically after reports from 3 different people,
-- waiting for a moderator. MODERATOR: hidden by a moderator. Hidden content is shown to nobody;
-- who hid it is in the audit log.
ALTER TABLE posts
    ADD COLUMN hidden_at     timestamptz,
    ADD COLUMN hidden_reason text,
    ADD CONSTRAINT posts_hidden CHECK ((hidden_at IS NULL) = (hidden_reason IS NULL)),
    ADD CONSTRAINT posts_hidden_reason CHECK (hidden_reason IN ('REPORTS', 'MODERATOR'));

ALTER TABLE comments
    ADD COLUMN hidden_at     timestamptz,
    ADD COLUMN hidden_reason text,
    ADD CONSTRAINT comments_hidden CHECK ((hidden_at IS NULL) = (hidden_reason IS NULL)),
    ADD CONSTRAINT comments_hidden_reason CHECK (hidden_reason IN ('REPORTS', 'MODERATOR'));

-- Flagged lifts (logged more than 300 m from the gym) wait for a moderator until reviewed_at is set.
-- A lift the moderator finds fake is deleted instead (docs/PLAN.md section 13.10).
ALTER TABLE lifts ADD COLUMN reviewed_at timestamptz;

CREATE INDEX lifts_flagged ON lifts (created_at DESC, id DESC) WHERE far_from_gym AND reviewed_at IS NULL;

-- Reports from users (docs/PLAN.md section 5.6). One per reporter and target, ever: reporting again
-- changes nothing. target_user_id is whose content it is, so the queue can show it and the rows go
-- when that account is purged. A moderator's decision resolves every open report on the target.
CREATE TABLE reports (
    id             uuid        PRIMARY KEY,
    reporter_id    uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    target_type    text        NOT NULL,
    target_id      uuid        NOT NULL,
    target_user_id uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    reason         text        NOT NULL,
    details        text,
    status         text        NOT NULL DEFAULT 'OPEN',
    created_at     timestamptz NOT NULL,
    resolved_at    timestamptz,

    CONSTRAINT reports_target_type CHECK (target_type IN ('POST', 'COMMENT', 'USER', 'LIFT')),
    CONSTRAINT reports_reason CHECK (reason IN (
        'SPAM', 'HARASSMENT', 'HATE', 'SEXUAL', 'VIOLENCE', 'SELF_HARM', 'FAKE_LIFT', 'IMPERSONATION', 'OTHER')),
    CONSTRAINT reports_details_length CHECK (char_length(details) <= 500),
    CONSTRAINT reports_status CHECK (status IN ('OPEN', 'ACTIONED', 'DISMISSED')),
    CONSTRAINT reports_resolved CHECK ((status = 'OPEN') = (resolved_at IS NULL)),
    CONSTRAINT reports_not_self CHECK (reporter_id <> target_user_id),
    CONSTRAINT reports_one_per_reporter UNIQUE (reporter_id, target_type, target_id)
);

-- The moderation queue: open reports, oldest first (the 24-hour target).
CREATE INDEX reports_open ON reports (created_at) WHERE status = 'OPEN';
CREATE INDEX reports_target ON reports (target_type, target_id);
CREATE INDEX reports_target_user ON reports (target_user_id);

-- In-app notifications (docs/PLAN.md sections 5.3 and 14.7). Each row is one event for one
-- recipient. dedup_key makes inserts idempotent where an event could be written twice. push_status
-- says whether the batching job pushed it, left it for the in-app list only, or has yet to decide.
CREATE TABLE notifications (
    id           uuid        PRIMARY KEY,
    recipient_id uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type         text        NOT NULL,
    actor_id     uuid        REFERENCES users (id) ON DELETE CASCADE,
    post_id      uuid        REFERENCES posts (id) ON DELETE CASCADE,
    comment_id   uuid        REFERENCES comments (id) ON DELETE CASCADE,
    gym_id       uuid        REFERENCES gyms (id) ON DELETE CASCADE,
    lift_type    text,
    content_kind text,
    dedup_key    text,
    created_at   timestamptz NOT NULL,
    read_at      timestamptz,
    push_status  text        NOT NULL DEFAULT 'PENDING',

    CONSTRAINT notifications_type CHECK (type IN (
        'LIKE', 'COMMENT', 'NEW_FOLLOWER', 'FOLLOW_REQUEST', 'FOLLOW_ACCEPTED', 'PASSED_ON_BOARD', 'CONTENT_REMOVED')),
    CONSTRAINT notifications_lift_type CHECK (lift_type IN ('SQUAT', 'BENCH', 'DEADLIFT', 'OHP')),
    CONSTRAINT notifications_content_kind CHECK (content_kind IN ('POST', 'COMMENT', 'LIFT', 'PROFILE')),
    CONSTRAINT notifications_push_status CHECK (push_status IN ('PENDING', 'SENT', 'SKIPPED')),
    CONSTRAINT notifications_not_self CHECK (actor_id IS NULL OR actor_id <> recipient_id),
    CONSTRAINT notifications_dedup_key_length CHECK (char_length(dedup_key) <= 200)
);

-- The inbox, newest first, and the unread badge.
CREATE INDEX notifications_inbox ON notifications (recipient_id, created_at DESC, id DESC);
CREATE INDEX notifications_unread ON notifications (recipient_id) WHERE read_at IS NULL;
-- The push batching job.
CREATE INDEX notifications_push_pending ON notifications (recipient_id, created_at) WHERE push_status = 'PENDING';
CREATE UNIQUE INDEX notifications_dedup ON notifications (dedup_key) WHERE dedup_key IS NOT NULL;
-- Cascading deletes (an account, a post or a comment going away) and the old-row clean-up.
CREATE INDEX notifications_actor ON notifications (actor_id) WHERE actor_id IS NOT NULL;
CREATE INDEX notifications_post ON notifications (post_id) WHERE post_id IS NOT NULL;
CREATE INDEX notifications_comment ON notifications (comment_id) WHERE comment_id IS NOT NULL;
CREATE INDEX notifications_gym ON notifications (gym_id) WHERE gym_id IS NOT NULL;
CREATE INDEX notifications_created_at ON notifications (created_at);

-- Per-type push switches. No row means push is on for that type.
CREATE TABLE notification_settings (
    user_id      uuid    NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type         text    NOT NULL,
    push_enabled boolean NOT NULL,

    PRIMARY KEY (user_id, type),
    CONSTRAINT notification_settings_type CHECK (type IN (
        'LIKE', 'COMMENT', 'NEW_FOLLOWER', 'FOLLOW_REQUEST', 'FOLLOW_ACCEPTED', 'PASSED_ON_BOARD'))
);

-- Expo push tokens, one row per device. A token moves to whoever registered it last.
CREATE TABLE push_tokens (
    token        text        PRIMARY KEY,
    user_id      uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    platform     text        NOT NULL,
    created_at   timestamptz NOT NULL,
    last_seen_at timestamptz NOT NULL,

    CONSTRAINT push_tokens_token_length CHECK (char_length(token) BETWEEN 10 AND 200),
    CONSTRAINT push_tokens_platform CHECK (platform IN ('ANDROID', 'IOS'))
);

CREATE INDEX push_tokens_user ON push_tokens (user_id, last_seen_at DESC);

-- One row per push actually sent, for the daily cap (5 a day by default). Rows older than two days
-- are deleted by the clean-up job.
CREATE TABLE push_sends (
    id            uuid        PRIMARY KEY,
    user_id       uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    sent_at       timestamptz NOT NULL,
    notifications integer     NOT NULL,

    CONSTRAINT push_sends_notifications CHECK (notifications >= 1)
);

CREATE INDEX push_sends_user ON push_sends (user_id, sent_at DESC);
CREATE INDEX push_sends_sent_at ON push_sends (sent_at);
