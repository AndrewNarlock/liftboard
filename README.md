# LiftBoard

A mobile app where lifters log lifts at real gyms and compete on per-gym leaderboards, like Strava
segments for lifting. (LiftBoard is a working name.)

## What it does

- **Gym map.** Real gyms from OpenStreetMap. The app opens on the map.
- **Leaderboards.** Each gym has boards for squat, bench and deadlift, ranked by the weight lifted
  and then reps. Filters cover division, age group, weight class, time range and "My bracket". A "Beat this"
  card shows the lift to beat.
- **Feed and social.** Record posts and text posts, likes and comments, follows, friends, blocks and
  private profiles.
- **Moderation and notifications.** Reports, a slur and spam filter, reversible bans, an admin page
  at `/admin/` with a second factor, an audit trail, and in-app notifications with batched pushes.
- **Levels, XP and achievements.** 59 badges, an achievements page and a three-badge showcase on
  the profile.
- **Workout tracker.** A private tracker on your own profile, with routines, saved exercises and a
  month calendar.
- **Themes.** Light and dark.

Lift videos (Phase 7) and the Premium subscription that unlocks verification (Phase 8) are not
built yet. Until then every lift is unverified, and the app shows only the Unverified board.

## Status

Phases 0 to 5 are done and tested on an Android phone. Phase 6 (hardening and release) is in
progress. All the free hardening work is done, and the project is paused before deployment: no
server, domain, store accounts or paid services yet. Still open in Phase 6: a board slowdown seen
on the seed data, and the release report. The full plan is in [docs/PLAN.md](docs/PLAN.md).

## Run it

You need:

- Git
- a JDK, version 17 or newer (Gradle downloads Java 21 itself)
- Node.js 24
- a database: either Docker Desktop, or PostgreSQL 16 with PostGIS installed directly (see
  [backend/README.md](backend/README.md#running-without-docker))

```bash
# 1. Backend and database (API on http://localhost:8080)
docker compose up --build
# or, without Docker, once the database is installed:
cd backend && ./gradlew bootRun --args='--spring.profiles.active=local'

# 2. In a second terminal: the app
cd mobile
npm install
npm start
```

The app needs a development build. It does not open in Expo Go. Install the build on your phone
and scan the QR code. [mobile/README.md](mobile/README.md) explains how to make the build and the
settings that let the phone reach your computer.

To check the backend by hand, run `curl http://localhost:8080/api/v1/health`.

On Windows, use `gradlew.bat` instead of `./gradlew`.

## Test it

```bash
cd backend && ./gradlew test         # fast tests, no database
cd backend && ./gradlew check        # unit + integration tests + coverage gate (needs a database)
cd mobile  && npm run typecheck && npm run lint && npm run test:ci
```

## What is where

```
backend/   Spring Boot API and worker (Java 21), organized by feature
mobile/    Expo app (TypeScript)
infra/     Docker Compose files, Caddy config, deploy script
tools/     API type generator, gym import, seed data, load tests
docs/      the plan, architecture, security, API contract, decisions, runbooks, legal drafts
.github/   CI and security scan workflows
```

Useful docs:

- [docs/architecture.md](docs/architecture.md): how the pieces fit together
- [docs/adr/](docs/adr/): why things are the way they are (one record per decision)
- [docs/security.md](docs/security.md): the security model
- [docs/runbooks/](docs/runbooks/): deploy, outage, leaked secret and moderation
- [docs/legal/](docs/legal/): drafts of the privacy policy and terms (a lawyer must review them
  before launch)
- [docs/store-checklist.md](docs/store-checklist.md): what the app stores need before submission

## Decisions still open

- App name and domain. The app identifier is `com.liftboard.app` for now. It can change freely
  until the first store submission.
- First launch city and gyms.

The other big decisions are settled. Accounts are built in-house
([ADR 0006](docs/adr/0006-in-house-authentication.md)). Users must be 18 or older. Boards rank by
the weight lifted, for the big three lifts only ([ADR 0020](docs/adr/0020-rank-by-weight-big-three-open-is-everyone.md)).
Lift videos are the only upload, and only for Premium
([ADR 0018](docs/adr/0018-upload-rules.md)).

## Testing on iPhone from Windows

Windows cannot run the iOS simulator. An iPhone needs an iOS build from Expo's cloud build service
(EAS), installed through TestFlight. iPhone testing is planned for the end of the project.

## Working on it

- Work happens one phase at a time, in the order of section 10 of the plan. `CLAUDE.md` holds the
  working agreements and the current phase. To start a phase with Claude Code:

  > Read CLAUDE.md and docs/PLAN.md. We are on Phase N. Do only that phase.

- Every feature ships with tests. CI must be green before merging.
- No secrets in the repo. `.env.example` lists the settings. Real values live in `.env` files,
  which Git ignores, and in GitHub Actions secrets.
- To change the API: change the code, run `./gradlew integrationTest -PupdateOpenApi` in
  `backend/`, then `npm run generate:api` in `mobile/`, and commit all three.
