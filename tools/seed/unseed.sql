-- Removes everything seed.sql and seed-social.sql created: the seed gyms (with every lift and post
-- at them, including those a real test account made during a load test), the seed lifters, and their
-- lifts, records, posts, likes, comments, follows and blocks. Real accounts that followed seed lifters
-- get their counts recounted.
--
--   psql -h localhost -U liftboard -d <database> -v ON_ERROR_STOP=1 -f tools/seed/unseed.sql

\set ON_ERROR_STOP on

BEGIN;

CREATE TEMP TABLE seed_gym ON COMMIT DROP AS SELECT id FROM gyms WHERE name LIKE 'Seed Gym %' AND source = 'USER';
CREATE TEMP TABLE seed_user ON COMMIT DROP AS SELECT id FROM users WHERE email LIKE '%@seed.invalid';

DELETE FROM posts WHERE gym_id IN (SELECT id FROM seed_gym) OR user_id IN (SELECT id FROM seed_user);
DELETE FROM gym_records WHERE gym_id IN (SELECT id FROM seed_gym) OR user_id IN (SELECT id FROM seed_user);
DELETE FROM lifts WHERE gym_id IN (SELECT id FROM seed_gym) OR user_id IN (SELECT id FROM seed_user);
DELETE FROM gym_submissions WHERE gym_id IN (SELECT id FROM seed_gym);
DELETE FROM gyms WHERE id IN (SELECT id FROM seed_gym);
DELETE FROM users WHERE id IN (SELECT id FROM seed_user);

-- Follows, blocks, likes and comments went with the lifters (ON DELETE CASCADE). Recount anyone left
-- whose counts no longer match.
WITH followers AS (SELECT followee_id AS id, count(*) AS n FROM follows WHERE status = 'ACCEPTED' GROUP BY followee_id),
     following AS (SELECT follower_id AS id, count(*) AS n FROM follows WHERE status = 'ACCEPTED' GROUP BY follower_id),
     friends AS (SELECT f.follower_id AS id, count(*) AS n FROM follows f
                 JOIN follows back ON back.follower_id = f.followee_id AND back.followee_id = f.follower_id
                                  AND back.status = 'ACCEPTED'
                 WHERE f.status = 'ACCEPTED' GROUP BY f.follower_id)
UPDATE users u
SET followers_count = coalesce(a.n, 0), following_count = coalesce(b.n, 0), friends_count = coalesce(c.n, 0)
FROM users x
LEFT JOIN followers a ON a.id = x.id
LEFT JOIN following b ON b.id = x.id
LEFT JOIN friends c ON c.id = x.id
WHERE u.id = x.id
  AND (u.followers_count, u.following_count, u.friends_count)
      IS DISTINCT FROM (coalesce(a.n, 0)::int, coalesce(b.n, 0)::int, coalesce(c.n, 0)::int);

COMMIT;

ANALYZE lifts;
ANALYZE gym_records;
ANALYZE follows;
ANALYZE posts;
ANALYZE likes;
