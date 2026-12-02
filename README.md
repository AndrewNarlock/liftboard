# LiftBoard

A mobile app where lifters log lifts at real gyms and compete on per-gym leaderboards, like Strava
segments for lifting. (LiftBoard is a working name.)

**Status:** Phases 1 to 4 are done and tested on an Android phone: accounts and profiles, the gym
map, lifts and leaderboards, and the feed and social side (follows, friends, blocks, posts, likes,
comments, the Following, Friends and Nearby tabs). Phase 5 (moderation and notifications: reports,
a slur and spam filter, a moderators' admin page at `/admin/`, bans, the audit trail, and in-app
notifications with batched pushes) is built, passes its automated tests, and was tested on a phone with the
Phase 4 post audience choice. Since Phase 2 the app needs a development build instead of
Expo Go ([mobile/README.md](mobile/README.md)). The full plan is in [docs/PLAN.md](docs/PLAN.md).

## Run it in five minutes

You need Git, a JDK (17 or newer), Node.js 24, and a database: either Docker Desktop, or PostgreSQL
16 with PostGIS installed directly ([backend/README.md](backend/README.md#running-without-docker)).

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

Open the LiftBoard development build on your phone and scan the QR code (a phone needs a
development build and two settings so it can reach your computer; see
[mobile/README.md](mobile/README.md)). After you sign in, the app opens on the gym map.

Check the backend by hand: `curl http://localhost:8080/api/v1/health`

## Test it

```bash
cd backend && ./gradlew check        # unit + integration tests + coverage gate (integration needs a database)
cd mobile  && npm run typecheck && npm run lint && npm run test:ci
```

On Windows use `gradlew.bat` in place of `./gradlew`. `./gradlew test` runs the backend tests that
need no database.

## What is where

```
backend/   Spring Boot API and worker (Java 21), organized by feature
mobile/    Expo app (TypeScript)
infra/     Docker Compose files, Caddy config, deploy script
tools/     API type generator, gym import, seed data, load tests
docs/      PLAN.md, architecture.md, api/openapi.json, adr/ (decisions), runbooks/
.github/   CI workflows
```

Start with [docs/architecture.md](docs/architecture.md) for how the pieces fit, and
[docs/adr/](docs/adr/) for why they are the way they are.

## Working on it

- Work happens one phase at a time, in the order of section 10 of the plan. `CLAUDE.md` holds the
  working agreements and the current phase. To start the next phase with Claude Code:

  > Read CLAUDE.md and docs/PLAN.md. We are on Phase 1. Do only that phase.

- Every feature ships with tests. CI must be green before merging.
- No secrets in the repo. `.env.example` lists the settings; real values live in `.env` files that
  Git ignores, and in GitHub Actions secrets.
- Changing the API: change the code, run `./gradlew integrationTest -PupdateOpenApi` in `backend/`,
  then `npm run generate:api` in `mobile/`, and commit all three.

## Testing on iPhone from Windows

Windows cannot run the iOS simulator. Since Phase 2 the app needs native code, so an iPhone needs
an iOS build from Expo's cloud build service (EAS), installed through TestFlight. iPhone testing is
planned for the end of the project.

## Decisions still open

Listed in section 11 of the plan: app name and domain, first launch city, and the subscription
policy. Auth is decided: built in-house ([ADR 0006](docs/adr/0006-in-house-authentication.md)). The app
identifier is `com.liftboard.app` for now; it can change freely until the first store submission.
