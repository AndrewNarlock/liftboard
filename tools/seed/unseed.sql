-- Removes everything seed.sql created: its gyms (with every lift logged at them, including lifts a
-- real test account logged during a load test), its lifters, and their lifts and records.
--
--   psql -h localhost -U liftboard -d <database> -v ON_ERROR_STOP=1 -f tools/seed/unseed.sql

\set ON_ERROR_STOP on

BEGIN;

CREATE TEMP TABLE seed_gym ON COMMIT DROP AS SELECT id FROM gyms WHERE name LIKE 'Seed Gym %' AND source = 'USER';
CREATE TEMP TABLE seed_user ON COMMIT DROP AS SELECT id FROM users WHERE email LIKE '%@seed.invalid';

DELETE FROM gym_records WHERE gym_id IN (SELECT id FROM seed_gym) OR user_id IN (SELECT id FROM seed_user);
DELETE FROM lifts WHERE gym_id IN (SELECT id FROM seed_gym) OR user_id IN (SELECT id FROM seed_user);
DELETE FROM gym_submissions WHERE gym_id IN (SELECT id FROM seed_gym);
DELETE FROM gyms WHERE id IN (SELECT id FROM seed_gym);
DELETE FROM users WHERE id IN (SELECT id FROM seed_user);

COMMIT;

ANALYZE lifts;
ANALYZE gym_records;
