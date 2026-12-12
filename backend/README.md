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
| `./gradlew seedCheck` | Leaderboard against an independent ranking on the 1,000,000-lift seed, with timings | a database seeded with `tools/seed/seed.sql` |

You can run the database in Docker (`docker compose up --build` from the repo root) or install it
directly on the computer, as below. Production always uses Docker; local development does not have to.

### Running without Docker

1. Install PostgreSQL 16 with the EDB installer from postgresql.org (Windows: Downloads > Windows).
   Keep the default port 5432 and remember the superuser password you choose.
2. When the installer finishes, let it open Stack Builder. Pick your PostgreSQL 16, then
   Spatial Extensions > PostGIS 3.5 bundle (the version CI and production use). Do not create the
   sample database it offers. Wait for it to finish before step 3.

   If step 3 later fails with `could not load library ".../postgis-3.dll"`, the PostGIS 3.5.3
   installer left `libwinpthread-1.dll` only in `bin\postgisgui`. From an administrator Command
   Prompt, copy it next to PostgreSQL's other libraries, then run step 3 again:

   ```cmd
   copy "C:\Program Files\PostgreSQL\16\bin\postgisgui\libwinpthread-1.dll" "C:\Program Files\PostgreSQL\16\bin\"
   ```
3. Create the databases once, from the repo root, as the superuser (it asks for that password):

   ```powershell
   & "C:\Program Files\PostgreSQL\16\bin\psql.exe" -U postgres -f infra\local-postgres-setup.sql
   ```

4. Start the API from `backend/`. With the `local` profile it finds the database without any
   settings:

   ```powershell
   .\gradlew.bat bootRun --args='--spring.profiles.active=local'
   ```

5. Run the integration tests against the `liftboard_test` database:

   ```powershell
   $env:LIFTBOARD_TEST_DB_URL = 'jdbc:postgresql://localhost:5432/liftboard_test'
   $env:LIFTBOARD_TEST_DB_USER = 'liftboard'
   $env:LIFTBOARD_TEST_DB_PASSWORD = 'liftboard_local_only'
   .\gradlew.bat check
   ```

The tests never clean tables (they keep their data unique), so `liftboard_test` grows slowly. To
start over, drop both databases and the role in pgAdmin, then run the setup script again.

## Layout

```
src/main/java/com/liftboard/
  common/        error format, request ids, audit log, text filter (shared by every feature)
  config/        security, CORS, clock, OpenAPI, settings
  system/        the health endpoint
  auth/ users/ media/   accounts, profiles, uploads (Phase 1)
  gyms/                 the map, search, OSM import, suggestions (Phase 2)
  lifts/ leaderboard/   lift logging, boards, records, stats (Phase 3)
  common/outbox/        the transactional outbox (Phase 3)
  feed/                 posts, likes, comments, the feed (Phase 4)
  moderation/ notifications/
                        reports, moderator actions, notifications and pushes (Phase 5)
src/main/resources/
  application*.yml     settings per profile: local, prod, worker, gym-import, staff
  static/admin/        the moderators' admin page (served at /admin/)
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
| `PUT`, `DELETE /api/v1/users/me/avatar` | signed in | Set (from an upload) or remove the avatar. Setting one is refused (403) while profile pictures are switched off |
| `POST /api/v1/users/me/body-weight` | signed in | Record body weight (private) |
| `GET /api/v1/users/{username}` | signed in | Another user's public profile |
| `POST /api/v1/media/uploads` | signed in | Pre-signed URL for one upload |
| `GET /api/v1/gyms?bbox=` | signed in | Gyms in the visible map area (at most 200) |
| `GET /api/v1/gyms/search`, `/gyms/nearby`, `/gyms/{id}` | signed in | Search by name or address, gyms near a point, one gym |
| `POST /api/v1/gyms/suggestions`, `/gyms/{id}/reports` | signed in, 10 a day | A missing gym or a problem, for a moderator |
| `POST /api/v1/lifts` | signed in, 20 a day | Log a lift; it goes on the Unverified board |
| `DELETE /api/v1/lifts/{id}` | the lift's owner | Delete one of my lifts |
| `GET /api/v1/users/{username}/lifts`, `/lift-stats` | signed in; private profiles only to their owner | Lift history; bests, progress and records held |
| `GET /api/v1/gyms/{id}/leaderboard`, `/leaderboard/beat-this` | signed in | A gym's board with filters and my row; the number to beat in my bracket |
| `GET /api/v1/gyms/{id}/records` | signed in | First place for each lift at a gym |
| `GET /api/v1/leaderboard/options` | signed in | Age groups, weight classes, and whether the Verified board is on |
| `GET /api/v1/users/{username}/posts`, `/feed`, `/posts/...`, follows and blocks | signed in | The Phase 4 social endpoints; see the contract |
| `POST /api/v1/reports` | signed in, 30 a day | Report a post, comment, profile or lift |
| `GET /api/v1/notifications`, `/unread-count`; `POST /notifications/read` | signed in | My notifications |
| `GET`, `PUT /api/v1/notifications/settings` | signed in | Push switches per type |
| `POST`, `DELETE /api/v1/notifications/devices` | signed in | Register or remove this phone's Expo push token |
| `GET /api/v1/users/me/progress`; `POST /users/me/progress/seen` | signed in | My level, and new badges and level-ups to celebrate once |
| `GET /api/v1/users/{username}/achievements` | signed in; badges of private profiles only to followers | Level, showcase and badges (every badge with progress on my own page) |
| `PUT /api/v1/users/me/showcase`, `/users/me/time-zone` | signed in | Pick up to 3 earned badges to show; send the phone's time zone |
| `/api/v1/users/me/exercises`, `/routines`, `/workouts` (and `/{id}`, `/routines/{id}/draft`, `/workouts/calendar`) | signed in; your own data only | The private workout tracker: exercises, routines (4 free, 50 Premium), workouts on a calendar (ADR 0022) |
| `POST /api/v1/admin/auth/sign-in` | public, 10 per IP per 15 min | Staff sign-in: password plus authenticator code |
| `/api/v1/admin/**` | staff tokens only; the audit log needs the admin role | The admin page's API: queue, actions, users, gym submissions, audit log |
| `GET /admin/` | public page; its API needs a staff token | The moderators' admin page |

The full contract, with every field, is `docs/api/openapi.json`.

## Running it locally

With no settings at all, the API uses development defaults: emails (including signup codes) are
written to the API log instead of being sent, uploaded files go to `~/.liftboard/media`, and the
secret keys are generated once and kept in `~/.liftboard/dev-keys.properties`, outside the repo
(delete it to start over; that also invalidates staff authenticator secrets). Sign in with Apple and
Google stay off until their client ids are set; see `.env.example`. Production refuses all of these
development modes.

## Moderation and the admin page

Moderators work at `/admin/` (`http://localhost:8080/admin/` locally). Staff roles are granted
only from the command line, with the `staff` profile (stop the API first):

```
gradlew.bat bootRun --args="--spring.profiles.active=local,staff --liftboard.staff.grant=YOUR_USERNAME --liftboard.staff.role=ADMIN"
```

It prints a secret for an authenticator app once. Details, production commands and the daily
routine: [docs/runbooks/moderation.md](../docs/runbooks/moderation.md). The page's helpers have
their own tests: `node --test "src/test/admin/*.test.mjs"` (Node 24, nothing to install).

Locally the API also runs the worker's scheduled jobs (outbox sweep, clean-up, push batching),
because there is only one process; set `LIFTBOARD_WORKER_ENABLED=false` to turn that off. Pushes go
through Expo's push service (`LIFTBOARD_PUSH_SENDER=expo`, the local default); use `log` to only
log them.
