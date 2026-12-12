-- V11: the workout tracker: saved exercises, routines (templates) and workouts on a calendar
-- (docs/PLAN.md section 19, docs/adr/0022). All of it is private to its owner.

-- Exercises to pick from. user_id NULL marks the built-in starter list everyone shares; any other row
-- belongs to one user and only they see it.
CREATE TABLE exercises (
    id         uuid        PRIMARY KEY,
    user_id    uuid        REFERENCES users (id) ON DELETE CASCADE,
    name       text        NOT NULL,
    created_at timestamptz NOT NULL,

    CONSTRAINT exercises_name CHECK (char_length(name) BETWEEN 1 AND 40)
);

-- No two exercises with the same name in one list (case ignored). A user's own name must also not
-- match a built-in one; the service checks that.
CREATE UNIQUE INDEX exercises_built_in_name ON exercises (lower(name)) WHERE user_id IS NULL;
CREATE UNIQUE INDEX exercises_user_name ON exercises (user_id, lower(name)) WHERE user_id IS NOT NULL;

-- A routine: a named template of exercises, each with planned sets.
CREATE TABLE routines (
    id         uuid        PRIMARY KEY,
    user_id    uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name       text        NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,

    CONSTRAINT routines_name CHECK (char_length(name) BETWEEN 1 AND 40)
);

CREATE INDEX routines_user ON routines (user_id, created_at);

-- The exercises of a routine, in order. An exercise in use cannot be deleted (no cascade).
CREATE TABLE routine_exercises (
    routine_id  uuid     NOT NULL REFERENCES routines (id) ON DELETE CASCADE,
    position    smallint NOT NULL,
    exercise_id uuid     NOT NULL REFERENCES exercises (id),

    PRIMARY KEY (routine_id, position),
    CONSTRAINT routine_exercises_position CHECK (position BETWEEN 0 AND 19)
);

CREATE INDEX routine_exercises_exercise ON routine_exercises (exercise_id);

-- The planned sets of each exercise in a routine.
CREATE TABLE routine_sets (
    routine_id        uuid         NOT NULL,
    exercise_position smallint     NOT NULL,
    set_position      smallint     NOT NULL,
    weight_kg         numeric(6,2) NOT NULL,
    reps              smallint     NOT NULL,

    PRIMARY KEY (routine_id, exercise_position, set_position),
    FOREIGN KEY (routine_id, exercise_position) REFERENCES routine_exercises (routine_id, position) ON DELETE CASCADE,
    CONSTRAINT routine_sets_position CHECK (set_position BETWEEN 0 AND 9),
    CONSTRAINT routine_sets_weight CHECK (weight_kg BETWEEN 0 AND 1000),
    CONSTRAINT routine_sets_reps CHECK (reps BETWEEN 1 AND 100)
);

-- A finished workout on a calendar day. It keeps the routine's name and each exercise's name, so the
-- history still reads right after the routine or an exercise is deleted or renamed.
CREATE TABLE workouts (
    id           uuid        PRIMARY KEY,
    user_id      uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    routine_id   uuid        REFERENCES routines (id) ON DELETE SET NULL,
    name         text        NOT NULL,
    -- The lifter's own calendar day, as the phone sent it.
    performed_on date        NOT NULL,
    created_at   timestamptz NOT NULL,
    updated_at   timestamptz NOT NULL,

    CONSTRAINT workouts_name CHECK (char_length(name) BETWEEN 1 AND 40)
);

CREATE INDEX workouts_user_day ON workouts (user_id, performed_on);
CREATE INDEX workouts_routine ON workouts (routine_id, performed_on DESC, created_at DESC) WHERE routine_id IS NOT NULL;

CREATE TABLE workout_exercises (
    workout_id    uuid     NOT NULL REFERENCES workouts (id) ON DELETE CASCADE,
    position      smallint NOT NULL,
    exercise_id   uuid     REFERENCES exercises (id) ON DELETE SET NULL,
    exercise_name text     NOT NULL,

    PRIMARY KEY (workout_id, position),
    CONSTRAINT workout_exercises_position CHECK (position BETWEEN 0 AND 19),
    CONSTRAINT workout_exercises_name CHECK (char_length(exercise_name) BETWEEN 1 AND 40)
);

CREATE INDEX workout_exercises_exercise ON workout_exercises (exercise_id) WHERE exercise_id IS NOT NULL;

-- What was actually lifted. Zero reps means the set was skipped.
CREATE TABLE workout_sets (
    workout_id        uuid         NOT NULL,
    exercise_position smallint     NOT NULL,
    set_position      smallint     NOT NULL,
    weight_kg         numeric(6,2) NOT NULL,
    reps              smallint     NOT NULL,

    PRIMARY KEY (workout_id, exercise_position, set_position),
    FOREIGN KEY (workout_id, exercise_position) REFERENCES workout_exercises (workout_id, position) ON DELETE CASCADE,
    CONSTRAINT workout_sets_position CHECK (set_position BETWEEN 0 AND 9),
    CONSTRAINT workout_sets_weight CHECK (weight_kg BETWEEN 0 AND 1000),
    CONSTRAINT workout_sets_reps CHECK (reps BETWEEN 0 AND 100)
);

-- The built-in starter list. Fixed ids, so every database has the same ones.
INSERT INTO exercises (id, user_id, name, created_at) VALUES
    ('00000000-0000-7000-8000-000000000101', NULL, 'Bench Press', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000102', NULL, 'Incline Bench Press', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000103', NULL, 'Dumbbell Bench Press', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000104', NULL, 'Overhead Press', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000105', NULL, 'Dips', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000106', NULL, 'Squat', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000107', NULL, 'Front Squat', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000108', NULL, 'Leg Press', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000109', NULL, 'Lunge', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000110', NULL, 'Leg Curl', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000111', NULL, 'Leg Extension', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000112', NULL, 'Calf Raise', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000113', NULL, 'Deadlift', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000114', NULL, 'Romanian Deadlift', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000115', NULL, 'Hip Thrust', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000116', NULL, 'Barbell Row', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000117', NULL, 'Dumbbell Row', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000118', NULL, 'Pull-up', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000119', NULL, 'Chin-up', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000120', NULL, 'Lat Pulldown', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000121', NULL, 'Seated Cable Row', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000122', NULL, 'Face Pull', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000123', NULL, 'Lateral Raise', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000124', NULL, 'Bicep Curl', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000125', NULL, 'Hammer Curl', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000126', NULL, 'Tricep Pushdown', '2026-12-07T00:00:00Z'),
    ('00000000-0000-7000-8000-000000000127', NULL, 'Skull Crusher', '2026-12-07T00:00:00Z');
