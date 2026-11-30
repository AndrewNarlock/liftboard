# seed

Seed data for development, correctness checks and load tests (docs/PLAN.md section 8).

- `seed.sql` (Phase 3): 500 gyms, 100,000 lifters and 1,000,000 lifts, with the awkward cases mixed
  in (exact ties, hidden lifters, lifters who hide body stats, verified lifts, old lifts, lifts in a
  division other than the lifter's current one).
- `seed-social.sql` (Phase 4, run after `seed.sql`): about 3,000,000 follows (50 lifters follow 2,000
  each), 20,000 blocks, 500,000 posts, 1,500,000 likes and 300,000 comments, with 10% followers-only
  lifters and pending requests to them.
- `unseed.sql` removes both.

**Never run it against production.** The plan forbids fake lifters on real boards (section 11).
The seed gyms sit around latitude 0, longitude 0, so they never appear near real gyms on the map,
and every row is marked (`Seed Gym <n>`, `seed_<n>`, `@seed.invalid`) so it can be removed.

## Use it

```bash
# Add (one to two minutes each). Each refuses to run twice.
psql -h localhost -U liftboard -d liftboard_test -v ON_ERROR_STOP=1 -f tools/seed/seed.sql
psql -h localhost -U liftboard -d liftboard_test -v ON_ERROR_STOP=1 -f tools/seed/seed-social.sql

# Check the SQL leaderboard and the feed against reference queries on the seed (backend/)
./gradlew seedCheck            # with the LIFTBOARD_TEST_DB_* variables set, see backend/README.md

# Remove
psql -h localhost -U liftboard -d liftboard_test -v ON_ERROR_STOP=1 -f tools/seed/unseed.sql
```

On Windows use `"C:\Program Files\PostgreSQL\16\bin\psql.exe"` and `gradlew.bat`. The load tests in
`tools/loadtest/leaderboard.js` and `feed.js` run against an API started on a seeded database.
