# seed

Seed data for development, correctness checks and load tests (docs/PLAN.md section 8): 500 gyms,
100,000 lifters and 1,000,000 lifts, with the awkward cases mixed in (exact ties, hidden lifters,
lifters who hide body stats, verified lifts, old lifts, lifts in a division other than the lifter's
current one).

**Never run it against production.** The plan forbids fake lifters on real boards (section 11).
The seed gyms sit around latitude 0, longitude 0, so they never appear near real gyms on the map,
and every row is marked (`Seed Gym <n>`, `seed_<n>`, `@seed.invalid`) so it can be removed.

## Use it

```bash
# Add (one to two minutes). Refuses to run twice.
psql -h localhost -U liftboard -d liftboard_test -v ON_ERROR_STOP=1 -f tools/seed/seed.sql

# Check the SQL leaderboard against an independent ranking on the seeded gyms (backend/)
./gradlew seedCheck            # with the LIFTBOARD_TEST_DB_* variables set, see backend/README.md

# Remove
psql -h localhost -U liftboard -d liftboard_test -v ON_ERROR_STOP=1 -f tools/seed/unseed.sql
```

On Windows use `"C:\Program Files\PostgreSQL\16\bin\psql.exe"` and `gradlew.bat`. The load test in
`tools/loadtest/leaderboard.js` runs against an API started on a seeded database.
