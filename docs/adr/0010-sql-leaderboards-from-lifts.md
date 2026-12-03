# ADR 0010: Leaderboards ranked in SQL straight from the lifts table

- Status: accepted; the ranking metric and the open division were changed by ADR 0020
- Date: 2026-11-27

## Context

Each gym has five boards (four lifts and a total), two tiers (Verified and Unverified), and filters
for division, age group, weight class, time range and one-rep sets. The plan's long-term design is a
Redis sorted set per filter combination (section 6.2), but section 12 says to launch on PostgreSQL
alone, behind a `LeaderboardStore` interface, and move to Redis only when load tests demand it.

A gym's slice of the `lifts` table is small: the 1,000,000-lift seed averages 2,000 lifts per gym.
Each lift already keeps a snapshot of the lifter's age, body weight and division (section 4).

## Decision

`SqlLeaderboardStore` computes every board from `lifts` on every read: one pass over the slice of
the `(gym_id, lift_type, verification_status, e1rm_kg DESC)` index keeps each lifter's best lift
that matches the filters (`DISTINCT ON`), then `row_number()` ranks them. Ties go to whoever lifted
it first, then to the lower user id, so the order is total and keyset pages never overlap. Brackets
are derived from the snapshot at query time (an age group is an age range, a weight class a body
weight range), so changing a weight-class table is a one-line edit with no data migration.

`gym_records` (each lifter's best per gym, lift and tier) is kept by the outbox handler
(ADR 0011) and answers "who holds the record here" and "where does this lifter hold records".

Further rules decided here:

- The open division has no federation list of its own, so it uses the men's weight classes.
- A weight-class filter needs a division, because classes differ by division.
- Lifters who hide their body stats are left out of age-group and weight-class boards (otherwise
  filtering would reveal their bracket), except on their own screen. They stay on every other board,
  with the bracket hidden.
- "Appear on gym leaderboards" off removes a lifter from every board and record at once. A
  followers-only profile on its own does not: boards follow the leaderboard switch (plan section 14.2).
- The Verified tier is fully built but behind `liftboard.leaderboard.verified-board-enabled`
  (default off). With it off, the API answers 404 for that tier and the app hides its tab.

## Alternatives considered

- **Read every board from `gym_records`.** Fast for the unfiltered all-time board, but it holds one
  best per lifter overall, not per filter, so filtered boards would still need `lifts`. Two code
  paths for one board risk disagreeing.
- **Store age group and weight class on each lift.** Simpler filters, but a change to the class
  table would need a migration of every lift.
- **Redis sorted sets now.** Needs another service to run and keep in step, for load the app does
  not have yet (plan section 12).

## Consequences

- Boards are never stale: a lift shows up on the next read, with no queue in between.
- Measured on the 1,000,000-lift seed: 1,500 boards across 25 gyms matched an independent ranking,
  and the store answers a first page in 1.0 ms (p50) and 3.8 ms (p95). A page and the caller's own
  row come from one query that ranks the board once. Through the API on the development PC: p95
  34 ms at 503 boards a second (8 clients); it passes 100 ms only when the PC is saturated (20
  clients with no pause, 416 a second, p95 123 ms). See tools/loadtest/README.md.
- The store reads `users` (to drop hidden and deleted lifters, and to show names) and `lifts`,
  which belong to other features. It is read-only and recorded here, because filtering in the same
  query is what keeps ranks and pages correct. ArchUnit still keeps the Java code apart.
- Revisit when a gym's slice reaches hundreds of thousands of lifts or the load test misses its
  target: add a `RedisLeaderboardStore`, fed by the same outbox handler.
