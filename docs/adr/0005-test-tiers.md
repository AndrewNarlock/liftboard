# ADR 0005: Two backend test tiers, split by whether they need a database

- Status: accepted
- Date: 2026-11-11

## Context

`docs/PLAN.md` section 8 wants integration tests against a real PostgreSQL with PostGIS ("no mocks
for the database") through Testcontainers, which needs Docker. It also wants fast feedback, and
not every development machine has Docker: the first one used for this project did not.

## Decision

- **`./gradlew test`**: unit, web-layer (`@WebMvcTest` behind the real security rules) and
  architecture tests. No database, no Docker, about a minute.
- **`./gradlew integrationTest`**: tests tagged `integration`. They start the whole application
  against a real PostGIS and call it over HTTP. By default Testcontainers starts
  `postgis/postgis:16-3.5`. If `LIFTBOARD_TEST_DB_URL` (with `_USER` and `_PASSWORD`) is set, they
  use that database instead, so they also run on a machine without Docker.
- **`./gradlew check`** runs both, then the coverage gate (85% of lines in `domain/` and
  `service/` packages). CI runs `check`.

## Alternatives considered

- An in-memory database (H2) for speed: it has no PostGIS, and the plan forbids it for good reason.
- `@Testcontainers(disabledWithoutDocker = true)`: silently skips the tests. A skipped test looks
  like a passing one.
- A separate source set for integration tests: more Gradle configuration for the same result as a tag.

## Consequences

- Without Docker and without `LIFTBOARD_TEST_DB_URL`, `integrationTest` fails loudly. That is
  intended.
- An external test database must be disposable. The tests migrate it and leave their data behind.
- Local runs against another PostGIS version than CI are a convenience, not the reference. CI with
  the pinned image is.
