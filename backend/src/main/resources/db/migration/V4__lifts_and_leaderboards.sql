-- V4: lifts, per-gym records and the transactional outbox (Phase 3).
-- Design notes: docs/PLAN.md sections 4, 5.3, 5.4, 6.2 to 6.6 and 13.10; docs/adr/0010 and 0011.
-- Conventions are listed at the top of V2.

-- Logged lifts. Each row keeps a snapshot of the lifter at the time of the lift (age, body weight,
-- division), so a record stays in the bracket it was set in when the lifter ages up or changes
-- weight. Others only ever see the derived age group and weight class, never these raw values.
--
-- verification_status is written only by server code (from a video's review in Phase 7); the API
-- has no field that sets it. The phone's location is never stored: far_from_gym records only
-- whether it was more than 300 m from the gym (NULL when the app sent no location).
CREATE TABLE lifts (
    id                    uuid         PRIMARY KEY,
    user_id               uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    gym_id                uuid         NOT NULL REFERENCES gyms (id),
    lift_type             text         NOT NULL,
    weight_kg             numeric(6,2) NOT NULL,
    reps                  smallint     NOT NULL,
    e1rm_kg               numeric(6,2) NOT NULL,
    bodyweight_kg_at_lift numeric(5,2) NOT NULL,
    age_at_lift           smallint     NOT NULL,
    division_at_lift      text         NOT NULL,
    verification_status   text         NOT NULL DEFAULT 'UNVERIFIED',
    far_from_gym          boolean,
    note                  text,
    performed_at          timestamptz  NOT NULL,
    created_at            timestamptz  NOT NULL,

    CONSTRAINT lifts_lift_type CHECK (lift_type IN ('SQUAT', 'BENCH', 'DEADLIFT', 'OHP')),
    -- Per-lift ceilings are enforced by the application (LiftType); this is the absolute limit.
    CONSTRAINT lifts_weight CHECK (weight_kg BETWEEN 1 AND 600),
    CONSTRAINT lifts_reps CHECK (reps BETWEEN 1 AND 10),
    CONSTRAINT lifts_e1rm CHECK (e1rm_kg >= weight_kg),
    CONSTRAINT lifts_bodyweight CHECK (bodyweight_kg_at_lift BETWEEN 25 AND 350),
    CONSTRAINT lifts_age CHECK (age_at_lift BETWEEN 18 AND 120),
    CONSTRAINT lifts_division CHECK (division_at_lift IN ('MEN', 'WOMEN', 'OPEN')),
    CONSTRAINT lifts_verification_status CHECK (verification_status IN ('UNVERIFIED', 'VERIFIED')),
    CONSTRAINT lifts_note_length CHECK (char_length(note) <= 280)
);

-- Every board reads one slice: one gym, one lift, one tier, best first (docs/PLAN.md 13.10).
CREATE INDEX lifts_board ON lifts (gym_id, lift_type, verification_status, e1rm_kg DESC);
-- Lift history, the daily limit and personal stats.
CREATE INDEX lifts_user_recent ON lifts (user_id, performed_at DESC, id DESC);

-- Each lifter's best lift per gym, lift and tier: one row per (gym, lift, lifter, tier). Derived
-- from lifts by the outbox handler (LeaderboardOutboxHandler), so it can always be rebuilt. It
-- answers "who holds the record here" and "where does this lifter hold records" cheaply.
CREATE TABLE gym_records (
    gym_id              uuid         NOT NULL REFERENCES gyms (id),
    lift_type           text         NOT NULL,
    user_id             uuid         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    verification_status text         NOT NULL,
    -- If the best lift is deleted the row goes with it; the outbox event recomputes the next best.
    best_lift_id        uuid         NOT NULL REFERENCES lifts (id) ON DELETE CASCADE,
    best_e1rm_kg        numeric(6,2) NOT NULL,
    achieved_at         timestamptz  NOT NULL,
    updated_at          timestamptz  NOT NULL,

    PRIMARY KEY (gym_id, lift_type, user_id, verification_status),
    CONSTRAINT gym_records_lift_type CHECK (lift_type IN ('SQUAT', 'BENCH', 'DEADLIFT', 'OHP')),
    CONSTRAINT gym_records_verification_status CHECK (verification_status IN ('UNVERIFIED', 'VERIFIED'))
);

-- Record holders at a gym: best first, earlier lift first on a tie.
CREATE INDEX gym_records_rank
    ON gym_records (gym_id, lift_type, verification_status, best_e1rm_kg DESC, achieved_at);
CREATE INDEX gym_records_user ON gym_records (user_id);
CREATE INDEX gym_records_best_lift ON gym_records (best_lift_id);

-- The transactional outbox (docs/PLAN.md section 6.6). A change and its event are written in one
-- transaction; handlers run after commit and are idempotent, so nothing is lost if the process
-- dies and nothing breaks if an event runs twice. Processed events are deleted after a week.
CREATE TABLE outbox_events (
    id           uuid        PRIMARY KEY,
    event_type   text        NOT NULL,
    payload      jsonb       NOT NULL,
    created_at   timestamptz NOT NULL,
    available_at timestamptz NOT NULL,
    attempts     integer     NOT NULL DEFAULT 0,
    processed_at timestamptz,
    failed_at    timestamptz,
    last_error   text,

    CONSTRAINT outbox_events_type_length CHECK (char_length(event_type) BETWEEN 1 AND 64),
    CONSTRAINT outbox_events_attempts CHECK (attempts >= 0),
    CONSTRAINT outbox_events_last_error_length CHECK (char_length(last_error) <= 1000),
    CONSTRAINT outbox_events_one_outcome CHECK (processed_at IS NULL OR failed_at IS NULL)
);

-- Events waiting to run, oldest due first.
CREATE INDEX outbox_events_due ON outbox_events (available_at)
    WHERE processed_at IS NULL AND failed_at IS NULL;
-- The clean-up of old processed events.
CREATE INDEX outbox_events_processed ON outbox_events (processed_at) WHERE processed_at IS NOT NULL;
