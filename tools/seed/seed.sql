-- LiftBoard seed data for development, correctness checks and load tests (docs/PLAN.md section 8).
--
--   500 gyms, 100,000 lifters, 1,000,000 lifts, plus each lifter's best per gym (gym_records).
--
-- NEVER run this against production: the plan forbids fake lifters on real boards (section 11).
-- Everything it creates is marked so unseed.sql can remove it:
--   * gyms are named 'Seed Gym <n>' and sit in a 1-degree square around latitude 0, longitude 0
--     (in the Gulf of Guinea), far from any real gym on the map;
--   * lifters have usernames 'seed_<n>' and emails '<n>@seed.invalid', and no way to sign in.
--
-- Awkward cases are included on purpose: exact ties, lifters who hide body stats or stay off the
-- boards, verified lifts, lifts in a different division than the lifter's current one, and old lifts.
--
-- Run (takes a minute or two):
--   psql -h localhost -U liftboard -d <database> -v ON_ERROR_STOP=1 -f tools/seed/seed.sql

\set ON_ERROR_STOP on

BEGIN;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM gyms WHERE name LIKE 'Seed Gym %') THEN
        RAISE EXCEPTION 'Seed data is already present; run unseed.sql first.';
    END IF;
END $$;

-- Steadier numbers between runs (ids are still random, so rows differ in detail).
SELECT setseed(0.4242);

INSERT INTO gyms (id, name, address, latitude, longitude, source, status, created_at, updated_at)
SELECT gen_random_uuid(), 'Seed Gym ' || n, n || ' Seed Street', -0.5 + random(), -0.5 + random(), 'USER', 'ACTIVE',
       now(), now()
FROM generate_series(1, 500) AS n;

INSERT INTO users (id, email, username, display_name, birth_date, division, hide_body_stats, show_on_leaderboards,
                   email_verified_at, created_at, updated_at)
SELECT gen_random_uuid(),
       n || '@seed.invalid',
       'seed_' || n,
       'Seed Lifter ' || n,
       (current_date - make_interval(years => 18 + floor(random() * 52)::int, days => floor(random() * 365)::int))::date,
       CASE WHEN r < 0.55 THEN 'MEN' WHEN r < 0.9 THEN 'WOMEN' ELSE 'OPEN' END,
       random() < 0.10,
       random() < 0.95,
       now(), now(), now()
FROM (SELECT n, random() AS r FROM generate_series(1, 100000) AS n) AS s;

CREATE TEMP TABLE seed_gym ON COMMIT DROP AS
SELECT id, row_number() OVER (ORDER BY id) AS n FROM gyms WHERE name LIKE 'Seed Gym %';
CREATE UNIQUE INDEX ON seed_gym (n);

CREATE TEMP TABLE seed_user ON COMMIT DROP AS
SELECT id, division, birth_date, row_number() OVER (ORDER BY id) AS n
FROM users WHERE email LIKE '%@seed.invalid';
CREATE UNIQUE INDEX ON seed_user (n);

-- Each lift: a random lifter, mostly at their home gym; a weight that depends on the lift and the
-- division, rounded to 2.5 kg (so ties are common); 1 to 10 reps, low reps more often; a time in
-- the last two years. The estimate uses exactly the server's Epley rounding (Strength.java).
INSERT INTO lifts (id, user_id, gym_id, lift_type, weight_kg, reps, e1rm_kg, bodyweight_kg_at_lift, age_at_lift,
                   division_at_lift, verification_status, performed_at, created_at)
SELECT gen_random_uuid(), u.id, g.id, x.lift_type, x.weight_kg, x.reps,
       CASE WHEN x.reps = 1 THEN x.weight_kg
            ELSE round(x.weight_kg * (1 + round(x.reps / 30.0, 4)), 2) END,
       x.bodyweight, greatest(18, extract(year FROM age(x.performed_at::date, u.birth_date))::int),
       CASE WHEN p.r_division < 0.05 THEN 'OPEN' ELSE u.division END,
       CASE WHEN p.r_tier < 0.10 THEN 'VERIFIED' ELSE 'UNVERIFIED' END,
       x.performed_at, x.performed_at
FROM (
    SELECT 1 + floor(random() * 100000)::int AS user_n, random() AS r_home, random() AS r_gym, random() AS r_lift,
           random() AS r_weight, random() AS r_reps, random() AS r_bw, random() AS r_time, random() AS r_tier,
           random() AS r_division
    FROM generate_series(1, 1000000)
) AS p
JOIN seed_user u ON u.n = p.user_n
JOIN seed_gym g ON g.n = CASE WHEN p.r_home < 0.8 THEN 1 + (p.user_n % 500) ELSE 1 + floor(p.r_gym * 500)::int END
CROSS JOIN LATERAL (
    SELECT t.lift_type,
           least(t.ceiling, greatest(20, round(t.base * (CASE WHEN u.division = 'WOMEN' THEN 0.65 ELSE 1 END)
                                               * (0.5 + p.r_weight) / 2.5) * 2.5))::numeric(6, 2) AS weight_kg,
           (1 + floor(p.r_reps * p.r_reps * 10))::int AS reps,
           round((50 + p.r_bw * 80)::numeric, 1)::numeric(5, 2) AS bodyweight,
           now() - make_interval(secs => floor(p.r_time * 730 * 86400)::int) AS performed_at
    FROM (VALUES (0, 'SQUAT', 140, 600), (1, 'BENCH', 100, 450), (2, 'DEADLIFT', 170, 600))
         AS t(i, lift_type, base, ceiling)
    WHERE t.i = floor(p.r_lift * 3)::int
) AS x;

-- What the outbox handler would have built lift by lift: each lifter's best per gym, lift and tier
-- (the heaviest set, then the most reps).
INSERT INTO gym_records (gym_id, lift_type, user_id, verification_status, best_lift_id, best_weight_kg, best_reps,
                         achieved_at, updated_at)
SELECT DISTINCT ON (l.gym_id, l.lift_type, l.user_id, l.verification_status)
       l.gym_id, l.lift_type, l.user_id, l.verification_status, l.id, l.weight_kg, l.reps, l.performed_at, now()
FROM lifts l
JOIN seed_user u ON u.id = l.user_id
ORDER BY l.gym_id, l.lift_type, l.user_id, l.verification_status, l.weight_kg DESC, l.reps DESC, l.performed_at, l.id;

COMMIT;

ANALYZE gyms;
ANALYZE users;
ANALYZE lifts;
ANALYZE gym_records;

SELECT (SELECT count(*) FROM gyms WHERE name LIKE 'Seed Gym %') AS seed_gyms,
       (SELECT count(*) FROM users WHERE email LIKE '%@seed.invalid') AS seed_lifters,
       (SELECT count(*) FROM lifts l JOIN users u ON u.id = l.user_id WHERE u.email LIKE '%@seed.invalid') AS seed_lifts;
