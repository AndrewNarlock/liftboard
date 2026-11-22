# backend

The LiftBoard API and background worker: Java 21, Spring Boot 4.1, PostgreSQL 16 with PostGIS.

You need a JDK (17 or newer) to start Gradle. Gradle downloads Java 21 itself if you do not have
it. On Windows use `gradlew.bat` instead of `./gradlew`.

## Commands

| Command | What it does | Needs |
| --- | --- | --- |
| `./gradlew test` | Unit, web-layer and architecture tests | nothing |
| `./gradlew integrationTest` | Whole application against a real PostGIS, over HTTP | Docker, or a database (below) |
| `./gradlew check` | Both, plus the coverage gate. This is what CI runs | same |
| `./gradlew bootRun --args='--spring.profiles.active=local'` | Run the API on port 8080 | a database on localhost:5432 |
| `./gradlew integrationTest -PupdateOpenApi` | Refresh `docs/api/openapi.json` after an API change | same as integrationTest |

The usual way to run everything is `docker compose up --build` from the repo root.

### Integration tests without Docker

Point them at any disposable PostgreSQL 16 with PostGIS and pg_trgm available:

```bash
export LIFTBOARD_TEST_DB_URL=jdbc:postgresql://localhost:5432/liftboard_test
export LIFTBOARD_TEST_DB_USER=liftboard
export LIFTBOARD_TEST_DB_PASSWORD=...
./gradlew integrationTest
```

## Layout

```
src/main/java/com/liftboard/
  common/        error format, request ids (shared by every feature)
  config/        security, CORS, clock, OpenAPI, settings
  system/        the health endpoint
  auth/ users/ media/ gyms/ lifts/ leaderboard/ feed/ moderation/ notifications/
                 empty until their phase; each will hold api/ service/ domain/ repository/
src/main/resources/
  application*.yml     settings per profile: local, prod, worker
  db/migration/        Flyway SQL; never edit a merged file, add a new one
src/test/java/com/liftboard/
  ArchitectureTest     the package rules
  integration/         tests that need the database
  support/             shared test setup
```

## Rules that tests enforce

- Controllers hold no logic and never return entities. Services never touch HTTP types; they throw
  `ApiException` with an `ErrorCode`.
- Every endpoint is closed unless `SecurityConfig` lists it as public.
- Every error leaves in one format (`ApiError`), with no stack trace or SQL.
- The running API must equal `docs/api/openapi.json`.
- 85% line coverage on `domain/` and `service/` packages.

## Endpoints today

| Path | Who | Purpose |
| --- | --- | --- |
| `GET /api/v1/health` | public | The app checks that the service and its database work |
| `GET /actuator/health`, `/liveness`, `/readiness` | Docker and Caddy only | Container health, on the internal management port 8081 (never published) |
| `GET /v3/api-docs` | local and test profiles only | The generated OpenAPI document |
| `POST /api/v1/auth/signup`, `/signup/verify`, `/signup/resend` | public, rate limited | Email signup with a 6-digit emailed code |
| `POST /api/v1/auth/login`, `/social` | public, rate limited | Sign in with a password, or with Apple or Google |
| `POST /api/v1/auth/refresh`, `/logout` | public (the refresh token is the credential) | Rotate tokens, sign out one device |
| `POST /api/v1/auth/logout-all` | signed in | Sign out every device |
| `POST /api/v1/auth/password-reset`, `/password-reset/confirm` | public, rate limited | Forgotten password with an emailed code |
| `GET /api/v1/auth/username-availability` | public, rate limited | Signup form check |
| `GET`, `PATCH`, `DELETE /api/v1/users/me` | signed in | Own profile and settings; delete the account |
| `GET /api/v1/users/me/export` | signed in | Download my data |
| `PUT`, `DELETE /api/v1/users/me/avatar` | signed in | Set (from an upload) or remove the avatar |
| `POST /api/v1/users/me/body-weight` | signed in | Record body weight (private) |
| `GET /api/v1/users/{username}` | signed in | Another user's public profile |
| `POST /api/v1/media/uploads` | signed in | Pre-signed URL for one upload |

The full contract, with every field, is `docs/api/openapi.json`.

## Running it locally

With no settings at all, the API uses development defaults: emails (including signup codes) are
written to the API log instead of being sent, uploaded files go to `~/.liftboard/media`, and the
signing keys are random on each start (you stay signed in, because refresh tokens are kept in the
database). Sign in with Apple and Google stay off until their client ids are set; see
`.env.example`. Production refuses all of these development modes.
