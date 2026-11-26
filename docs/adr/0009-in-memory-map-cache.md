# ADR 0009: Cache map answers in the API's memory, not in Redis

- Status: accepted
- Date: 2026-11-25

## Context

docs/PLAN.md section 6.1 caches map answers in Redis for 5 minutes, keyed by a rounded rectangle,
so many people looking at the same city share one database query. Section 12 starts with
PostgreSQL only and adds Redis when load tests show it is needed. Local development has no Docker,
and Redis does not run natively on Windows.

## Decision

- `GymAreaCache` keeps map answers in the API process with Caffeine (already a dependency):
  5-minute expiry, at most 10,000 entries.
- The key is the visible box grown outward to a grid whose cell is a quarter of the box's size,
  rounded down to a power of two (`BoundingBox.snappedToGrid`). Nearby requests at the same zoom
  share one key; the answer may include a few gyms just off screen.
- A gym change made by the API clears the cache. The OSM import runs as its own process, so its
  changes show up when entries expire (at most 5 minutes).

## Alternatives considered

- Redis now: shared between API instances and survives restarts, but one more service to run and
  secure, for a single-server launch where the database query takes a few milliseconds.
- No cache: the GiST bounding-box query is already fast (p95 11.5 ms for 2,800 requests a second on
  a development PC, measured 2026-11-25). The cache costs little and keeps the database free
  for writes as traffic grows.

## Consequences

- Nothing new to run. With more than one API instance each has its own cache; that only means more
  database queries, never wrong answers beyond the 5-minute expiry.
- If load tests show the database straining, move the cache to Redis behind the same `get`/`clear`
  methods.
