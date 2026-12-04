# loadtest

[k6](https://k6.io) scripts that check the latency targets in docs/PLAN.md section 6.7. k6 is free
and open source; install it once with `winget install k6` (Windows) or see k6.io.

## map.js (Phase 2)

Twenty simulated users pan and zoom around the seeded area for a minute. Passes when
`GET /api/v1/gyms` answers in under 150 ms at p95 with fewer than 1% errors.

1. Start the API with gyms imported (`tools/gym-import/README.md`).
2. Create an account to sign in with (any account works; use one made only for testing).
3. Run:

   ```bash
   k6 run -e API_URL=http://localhost:8080 -e EMAIL=you@example.com -e PASSWORD=... tools/loadtest/map.js
   ```

Results so far: on a development PC (2026-11-25), with 108 gyms and the same traffic shape driven
by a Node script instead of k6: p50 6 ms, p95 11.5 ms, p99 19 ms, no errors, about 2,800 requests a
second. Production numbers come from the weekly run planned for Phase 6.

## leaderboard.js (Phase 3)

Twenty simulated users browse random gym boards with random filters for a minute while one user
logs 20 lifts (the daily limit). Passes when `GET /api/v1/gyms/{id}/leaderboard` answers in under
100 ms at p95 and `POST /api/v1/lifts` in under 300 ms, with fewer than 1% errors.

1. Seed a database (`tools/seed/README.md`) and start the API on it.
2. Create an account made only for testing; the run logs 20 lifts with it at seed gyms.
3. Run:

   ```bash
   k6 run -e API_URL=http://localhost:8080 -e EMAIL=you@example.com -e PASSWORD=... tools/loadtest/leaderboard.js
   ```

4. Remove the seed afterwards with `tools/seed/unseed.sql` (it also removes the test lifts).

Results so far, on the development PC (2026-11-27, 8 cores shared by the API, PostgreSQL and the
load generator), on the 1,000,000-lift seed, with a Node script driving the same traffic shape as
k6 (no pause between requests):

| Clients | Boards per second | Board p50 | Board p95 | Log a lift p95 |
| --- | --- | --- | --- | --- |
| 8 | 503 | 11 ms | 34 ms | 162 ms |
| 20 | 416 | 37 ms | 123 ms | 180 ms |

At 8 clients both targets hold. At 20 clients with no pause the PC is saturated and requests queue,
so the board p95 passes 100 ms; the database part of each board stays at a few milliseconds
(`./gradlew seedCheck`: first page p50 1.0 ms, p95 3.8 ms). The weekly run against the real server
in Phase 6 decides whether a Redis store is needed (docs/adr/0010).

Phase 6 (2026-12-04), after boards switched to ranking by weight (ADR 0020), with k6 1.8.3 itself
on the same PC and seed, 20 clients, no pause, after `ANALYZE`: board p50 53 ms, p95 179 ms at 240
boards a second; log a lift p95 288 ms; no errors. That is slower than the Phase 3 run (p95 123 ms at
416 a second) and is being investigated before the weekly run on the real server.

## feed.js (Phase 4)

Twenty simulated users read the feed for a minute: the Following tab (first page and the next),
Nearby at random points in the seed area, Friends, a random lifter's posts, and a post's comments.
Setup follows up to 150 seed lifters with the test account, so Following has real fan-in. Passes
when `GET /api/v1/feed`, profile posts and comments answer in under 250 ms at p95 with fewer than 1%
errors.

1. Seed a database with `tools/seed/seed.sql` and then `tools/seed/seed-social.sql`, and start the
   API on it.
2. Create an account made only for testing.
3. Run:

   ```bash
   k6 run -e API_URL=http://localhost:8080 -e EMAIL=you@example.com -e PASSWORD=... tools/loadtest/feed.js
   ```

4. Remove the seed afterwards with `tools/seed/unseed.sql`.

Results so far, on the development PC (2026-11-27, 8 cores shared by the API, PostgreSQL and the
load generator), on the social seed (100,000 lifters, 3.0 million follows, 502,000 posts, 1.5 million
likes), with a Node script driving the same traffic shape as k6 (no pause between requests). Errors:
none.

| Clients | Feed pages per second | Feed p50 | Feed p95 | Profile posts p95 | Comments p95 |
| --- | --- | --- | --- | --- | --- |
| 8 | 614 | 7 ms | 32 ms | 13 ms | 9 ms |
| 20 | 610 | 19 ms | 68 ms | 50 ms | 43 ms |

At 20 clients the PC is saturated (throughput stops growing and requests queue), and the feed p95
is still well under 250 ms. The database part alone (`./gradlew seedCheck`, warm): Following pages
p95 18 ms including lifters who follow about 2,000 people, Nearby p95 17 ms. Right after seeding,
with nothing cached yet, the Following p95 was 154 ms; the seed script now ends with
`VACUUM ANALYZE` so index-only scans need no heap reads, as they would in normal running.
