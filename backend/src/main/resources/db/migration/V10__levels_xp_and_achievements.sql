-- V10: levels, XP and achievements (docs/PLAN.md section 18, docs/adr/0021).

-- One row per lifter once anything has counted toward their progress. No row means level 1, 0 XP.
CREATE TABLE user_progress (
    user_id       uuid        PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    total_xp      bigint      NOT NULL DEFAULT 0,
    level         smallint    NOT NULL DEFAULT 1,
    -- The level the app last celebrated, so a level-up is shown once.
    level_seen    smallint    NOT NULL DEFAULT 1,
    -- The phone's IANA time zone, for local days and weeks. Checked by the server against the known zones.
    time_zone     text        NOT NULL DEFAULT 'UTC',
    -- Which version of the rules last re-checked this lifter; the backfill job re-checks older ones.
    rules_version smallint    NOT NULL DEFAULT 0,
    updated_at    timestamptz NOT NULL,

    CONSTRAINT user_progress_total_xp CHECK (total_xp >= 0),
    CONSTRAINT user_progress_level CHECK (level BETWEEN 1 AND 999),
    CONSTRAINT user_progress_level_seen CHECK (level_seen BETWEEN 1 AND 999),
    CONSTRAINT user_progress_time_zone CHECK (char_length(time_zone) BETWEEN 1 AND 64)
);

-- The XP ledger. Taking XP back sets reversed_at; rows are never updated otherwise.
CREATE TABLE xp_events (
    id          uuid        PRIMARY KEY,
    user_id     uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    source      text        NOT NULL,
    source_key  text        NOT NULL,
    -- No foreign key: when the lift is deleted, its XP is taken back and the row stays as history.
    lift_id     uuid,
    local_date  date,
    amount      integer     NOT NULL,
    created_at  timestamptz NOT NULL,
    reversed_at timestamptz,

    CONSTRAINT xp_events_source CHECK (source IN (
        'LIFT', 'FIRST_OF_DAY', 'PERSONAL_BEST', 'PASSED', 'TOOK_FIRST', 'VERIFIED', 'ACHIEVEMENT')),
    CONSTRAINT xp_events_amount CHECK (amount >= 0),
    CONSTRAINT xp_events_source_key_length CHECK (char_length(source_key) <= 200)
);

-- At most one live entry per user, source and key: a repeated event never pays twice.
CREATE UNIQUE INDEX xp_events_live ON xp_events (user_id, source, source_key) WHERE reversed_at IS NULL;
-- Daily limits.
CREATE INDEX xp_events_day ON xp_events (user_id, source, local_date) WHERE reversed_at IS NULL;

-- Achievements a lifter has earned. lift_id is the lift that unlocked it, so a moderator removing that
-- lift can take the achievement back.
CREATE TABLE user_achievements (
    user_id         uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    achievement_key text        NOT NULL,
    earned_at       timestamptz NOT NULL,
    lift_id         uuid,
    -- A plate club reached with a verified lift shows the green check.
    verified        boolean     NOT NULL DEFAULT false,
    -- When the app showed the unlock; null until then.
    seen_at         timestamptz,

    PRIMARY KEY (user_id, achievement_key),
    CONSTRAINT user_achievements_key CHECK (achievement_key ~ '^[a-z0-9_]{1,40}$')
);

CREATE INDEX user_achievements_lift ON user_achievements (lift_id) WHERE lift_id IS NOT NULL;

-- Up to 3 earned badges shown under the name. Revoking an achievement removes it from the showcase.
CREATE TABLE achievement_showcase (
    user_id         uuid     NOT NULL,
    slot            smallint NOT NULL,
    achievement_key text     NOT NULL,

    PRIMARY KEY (user_id, slot),
    CONSTRAINT achievement_showcase_once UNIQUE (user_id, achievement_key),
    CONSTRAINT achievement_showcase_earned FOREIGN KEY (user_id, achievement_key)
        REFERENCES user_achievements (user_id, achievement_key) ON DELETE CASCADE,
    CONSTRAINT achievement_showcase_slot CHECK (slot BETWEEN 1 AND 3)
);

-- Since when someone has held each first place, for King of the Hill.
CREATE TABLE first_places (
    user_id   uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    gym_id    uuid        NOT NULL REFERENCES gyms (id) ON DELETE CASCADE,
    lift_type text        NOT NULL,
    tier      text        NOT NULL,
    since     timestamptz NOT NULL,

    PRIMARY KEY (user_id, gym_id, lift_type, tier),
    CONSTRAINT first_places_lift_type CHECK (lift_type IN ('SQUAT', 'BENCH', 'DEADLIFT')),
    CONSTRAINT first_places_tier CHECK (tier IN ('UNVERIFIED', 'VERIFIED'))
);

CREATE INDEX first_places_board ON first_places (gym_id, lift_type, tier);
CREATE INDEX first_places_since ON first_places (since);

-- Notifications: an achievement unlock carries the badge's key and name, so the notifications feature
-- does not need the achievement list (docs/adr/0021).
ALTER TABLE notifications
    ADD COLUMN achievement_key  text,
    ADD COLUMN achievement_name text;
ALTER TABLE notifications DROP CONSTRAINT notifications_type;
ALTER TABLE notifications ADD CONSTRAINT notifications_type CHECK (type IN (
    'LIKE', 'COMMENT', 'NEW_FOLLOWER', 'FOLLOW_REQUEST', 'FOLLOW_ACCEPTED', 'PASSED_ON_BOARD', 'CONTENT_REMOVED',
    'ACHIEVEMENT'));
ALTER TABLE notifications ADD CONSTRAINT notifications_achievement CHECK (
    (type = 'ACHIEVEMENT') = (achievement_key IS NOT NULL)
    AND (achievement_key IS NULL) = (achievement_name IS NULL));
ALTER TABLE notifications ADD CONSTRAINT notifications_achievement_length CHECK (
    char_length(achievement_key) <= 40 AND char_length(achievement_name) <= 60);

ALTER TABLE notification_settings DROP CONSTRAINT notification_settings_type;
ALTER TABLE notification_settings ADD CONSTRAINT notification_settings_type CHECK (type IN (
    'LIKE', 'COMMENT', 'NEW_FOLLOWER', 'FOLLOW_REQUEST', 'FOLLOW_ACCEPTED', 'PASSED_ON_BOARD', 'ACHIEVEMENT'));
