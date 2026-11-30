-- LiftBoard social seed (Phase 4): follows, blocks, posts, likes and comments for the lifters made
-- by seed.sql, for the feed's correctness check and load test (docs/PLAN.md Phase 4, section 8).
--
--   about 3,000,000 follows (every lifter follows about 30 others; 50 "heavy" lifters, seed_1 to
--   seed_50 by row order, follow 2,000 each), 20,000 blocks, 500,000 posts (150,000 record posts and
--   350,000 text posts, 60% of those about a seed gym), 1,500,000 likes and 300,000 comments.
--
-- Run seed.sql first. NEVER run this against production. Everything it creates belongs to seed
-- lifters, so unseed.sql removes it with them.
--
-- Awkward cases on purpose: 10% of lifters are followers-only, a third of the follows to them are
-- still pending requests, blocked pairs (whose follows are removed, as a real block does), posts at
-- the same instant, record posts whose lift is old, and followers-only posts (all posts without a
-- gym, every post by a followers-only lifter, and 20% of the others), as the API would leave them.
--
-- Run (takes a few minutes):
--   psql -h localhost -U liftboard -d <database> -v ON_ERROR_STOP=1 -f tools/seed/seed-social.sql

\set ON_ERROR_STOP on

BEGIN;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM users WHERE email LIKE '%@seed.invalid') THEN
        RAISE EXCEPTION 'Run seed.sql first.';
    END IF;
    IF EXISTS (SELECT 1 FROM posts p JOIN users u ON u.id = p.user_id WHERE u.email LIKE '%@seed.invalid') THEN
        RAISE EXCEPTION 'Social seed data is already present; run unseed.sql first.';
    END IF;
END $$;

SELECT setseed(0.2424);

CREATE TEMP TABLE seed_user ON COMMIT DROP AS
SELECT id, row_number() OVER (ORDER BY id) AS n FROM users WHERE email LIKE '%@seed.invalid';
CREATE UNIQUE INDEX ON seed_user (n);

CREATE TEMP TABLE seed_gym ON COMMIT DROP AS
SELECT id, row_number() OVER (ORDER BY id) AS n FROM gyms WHERE name LIKE 'Seed Gym %';
CREATE UNIQUE INDEX ON seed_gym (n);

UPDATE users SET profile_visibility = 'FOLLOWERS' WHERE email LIKE '%@seed.invalid' AND random() < 0.10;

-- Follows between random lifters. A pair drawn twice is kept once.
INSERT INTO follows (follower_id, followee_id, status, created_at, accepted_at)
SELECT a.id, b.id, 'ACCEPTED', p.t, p.t
FROM (SELECT 1 + floor(random() * 100000)::int AS fa, 1 + floor(random() * 100000)::int AS fb,
             now() - random() * interval '365 days' AS t
      FROM generate_series(1, 2900000)) AS p
JOIN seed_user a ON a.n = p.fa
JOIN seed_user b ON b.n = p.fb
WHERE a.id <> b.id
ON CONFLICT DO NOTHING;

-- Heavy followers: the plan's worst case for the Following feed (section 6.4).
INSERT INTO follows (follower_id, followee_id, status, created_at, accepted_at)
SELECT h.id, b.id, 'ACCEPTED', p.t, p.t
FROM seed_user h
CROSS JOIN LATERAL (SELECT 1 + floor(random() * 100000)::int AS fb, now() - random() * interval '365 days' AS t
                    FROM generate_series(1, 2000 + 0 * h.n)) AS p
JOIN seed_user b ON b.n = p.fb
WHERE h.n <= 50 AND h.id <> b.id
ON CONFLICT DO NOTHING;

UPDATE follows f SET status = 'PENDING', accepted_at = NULL
FROM users u
WHERE u.id = f.followee_id AND u.profile_visibility = 'FOLLOWERS' AND u.email LIKE '%@seed.invalid'
  AND random() < 0.33;

-- Blocks, and no follows across them, as a real block leaves it.
INSERT INTO blocks (blocker_id, blocked_id, created_at)
SELECT a.id, b.id, now()
FROM (SELECT 1 + floor(random() * 100000)::int AS fa, 1 + floor(random() * 100000)::int AS fb
      FROM generate_series(1, 20000)) AS p
JOIN seed_user a ON a.n = p.fa
JOIN seed_user b ON b.n = p.fb
WHERE a.id <> b.id
ON CONFLICT DO NOTHING;

DELETE FROM follows f USING blocks b WHERE f.follower_id = b.blocker_id AND f.followee_id = b.blocked_id;
DELETE FROM follows f USING blocks b WHERE f.follower_id = b.blocked_id AND f.followee_id = b.blocker_id;

-- Record posts of about 15% of the seed lifts, posted a few minutes after the lift.
INSERT INTO posts (id, user_id, kind, lift_id, gym_id, audience, body, old_rank, new_rank, created_at)
SELECT gen_random_uuid(), l.user_id, 'RECORD', l.id, l.gym_id,
       CASE WHEN a.profile_visibility = 'PUBLIC' AND random() < 0.8 THEN 'PUBLIC' ELSE 'FOLLOWERS' END,
       CASE WHEN random() < 0.5 THEN 'Seed caption' END,
       CASE WHEN r.new_rank > 1 AND random() < 0.8 THEN r.new_rank + 1 + floor(random() * 5)::int END,
       r.new_rank,
       l.performed_at + interval '5 minutes'
FROM lifts l
JOIN seed_user u ON u.id = l.user_id
JOIN users a ON a.id = l.user_id
CROSS JOIN LATERAL (SELECT 1 + floor(random() * 30)::int + 0 * l.reps AS new_rank) AS r
WHERE random() < 0.15;

-- Text posts: random authors, the last six months, 60% about a seed gym. Some share an instant.
INSERT INTO posts (id, user_id, kind, gym_id, audience, body, created_at)
SELECT gen_random_uuid(), u.id, 'TEXT', CASE WHEN p.with_gym THEN g.id END,
       CASE WHEN p.with_gym AND a.profile_visibility = 'PUBLIC' AND random() < 0.8 THEN 'PUBLIC'
            ELSE 'FOLLOWERS' END,
       'Seed post ' || p.i,
       date_trunc('second', now() - p.age)
FROM (SELECT i, 1 + floor(random() * 100000)::int AS fu, 1 + floor(random() * 500)::int AS fg,
             random() < 0.6 AS with_gym, random() * interval '180 days' AS age
      FROM generate_series(1, 350000) AS i) AS p
JOIN seed_user u ON u.n = p.fu
JOIN users a ON a.id = u.id
JOIN seed_gym g ON g.n = p.fg;

CREATE TEMP TABLE seed_post ON COMMIT DROP AS
SELECT p.id, row_number() OVER (ORDER BY p.id) AS n
FROM posts p JOIN seed_user u ON u.id = p.user_id;
CREATE UNIQUE INDEX ON seed_post (n);

INSERT INTO likes (post_id, user_id, created_at)
SELECT sp.id, u.id, now() - random() * interval '90 days'
FROM (SELECT 1 + floor(random() * (SELECT count(*) FROM seed_post))::int AS fp,
             1 + floor(random() * 100000)::int AS fu
      FROM generate_series(1, 1500000)) AS p
JOIN seed_post sp ON sp.n = p.fp
JOIN seed_user u ON u.n = p.fu
ON CONFLICT DO NOTHING;

INSERT INTO comments (id, post_id, user_id, body, created_at)
SELECT gen_random_uuid(), sp.id, u.id, 'Seed comment', now() - random() * interval '90 days'
FROM (SELECT 1 + floor(random() * (SELECT count(*) FROM seed_post))::int AS fp,
             1 + floor(random() * 100000)::int AS fu
      FROM generate_series(1, 300000)) AS p
JOIN seed_post sp ON sp.n = p.fp
JOIN seed_user u ON u.n = p.fu;

-- Counts, as the outbox handlers would have left them.
UPDATE posts p SET like_count = c.n
FROM (SELECT post_id, count(*) AS n FROM likes GROUP BY post_id) AS c
WHERE c.post_id = p.id;
UPDATE posts p SET comment_count = c.n
FROM (SELECT post_id, count(*) AS n FROM comments GROUP BY post_id) AS c
WHERE c.post_id = p.id;

WITH followers AS (SELECT followee_id AS id, count(*) AS n FROM follows WHERE status = 'ACCEPTED' GROUP BY followee_id),
     following AS (SELECT follower_id AS id, count(*) AS n FROM follows WHERE status = 'ACCEPTED' GROUP BY follower_id),
     friends AS (SELECT f.follower_id AS id, count(*) AS n FROM follows f
                 JOIN follows back ON back.follower_id = f.followee_id AND back.followee_id = f.follower_id
                                  AND back.status = 'ACCEPTED'
                 WHERE f.status = 'ACCEPTED' GROUP BY f.follower_id)
UPDATE users u
SET followers_count = coalesce(a.n, 0), following_count = coalesce(b.n, 0), friends_count = coalesce(c.n, 0)
FROM seed_user s
LEFT JOIN followers a ON a.id = s.id
LEFT JOIN following b ON b.id = s.id
LEFT JOIN friends c ON c.id = s.id
WHERE u.id = s.id;

COMMIT;

VACUUM ANALYZE users;
VACUUM ANALYZE follows;
VACUUM ANALYZE blocks;
VACUUM ANALYZE posts;
VACUUM ANALYZE likes;
VACUUM ANALYZE comments;
