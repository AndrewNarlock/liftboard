# Architecture

How LiftBoard is put together as of Phase 5. The target design is in [PLAN.md](PLAN.md); the
reasons behind individual choices are in [adr/](adr/). Update this file whenever a phase changes
the picture.

## What exists today

Phase 0 built the foundation. Phase 1 added accounts: email signup with an emailed code, password
login, Sign in with Apple and Google (Google on the server only so far), sessions with rotating
refresh tokens, password reset, profiles and settings, avatar uploads, data export and account
deletion. The worker now runs clean-up jobs. Phase 2 added gyms: an OpenStreetMap import, the map
(gyms in the visible area, clustered on the phone), search, nearby gyms, and suggestions and reports
that wait for a moderator. Phase 3 added lifts and leaderboards: logging a lift with a snapshot of
the lifter, per-gym boards with filters, the "Beat this" card, gym records, lifter stats, and the
transactional outbox that the worker sweeps. Phase 4 added the social side: follows with requests
for followers-only profiles, friends, blocks, people search and suggestions, and the feed (record
posts from lifts, text posts, likes, comments, and Following, Friends and Nearby tabs). Photo posts
were built then and removed at the start of Phase 6, and profile picture uploads were switched off
(docs/adr/0018).
Phase 5 added safety and notifications: reports on every post, comment, profile and lift, a slur and
spam filter, a moderators' admin page with a TOTP second factor, reversible bans that end sessions at
once, the audit trail for every moderator action, and in-app notifications with batched pushes.

```mermaid
flowchart LR
    Mobile["Mobile app<br/>Expo, React Native"] -->|"HTTPS, JSON"| Caddy
    Admin["Admin page in a browser<br/>staff only"] -->|"HTTPS"| Caddy
    Worker -.->|"pushes"| Expo["Expo push service<br/>to FCM and APNs"]
    Expo -.-> Mobile
    subgraph Server["One server, Docker Compose"]
        Caddy["Caddy<br/>HTTPS, blocks /actuator"] --> API["Spring Boot API"]
        Worker["Worker<br/>same image, profile 'worker'<br/>outbox sweep, push batching,<br/>clean-up and purge jobs"]
        API --> PG[("PostgreSQL 16<br/>+ PostGIS")]
        Worker --> PG
    end
```

Uploaded files go from the app straight to Cloudflare R2 through pre-signed URLs (local disk in
development). Map tiles come straight from OpenFreeMap to the phone; the API only sends gym points. Cloudflare in front of Caddy and Redis (optional) arrive in later phases.

### Signing in

Design in [ADR 0006](adr/0006-in-house-authentication.md); every control is listed in
[security.md](security.md).

1. **Signup** (`POST /auth/signup`) stores a pending request with the password already hashed
   (Argon2id) and emails a 6-digit code. If the email already has an account, its owner gets a
   warning email instead. The answer is `202` either way.
2. **Verify** (`POST /auth/signup/verify`) checks the code (stored as an HMAC, 15 minutes, 5
   attempts), creates the user and signs in.
3. A **session** is a 15-minute JWT access token plus a 30-day opaque refresh token, stored only
   as a SHA-256 hash. Each refresh claims the token with one conditional UPDATE and issues the next
   one in the same family; presenting a used token again revokes the whole family.
4. **Apple and Google**: the app sends the provider's ID token; the server checks the signature
   against the provider's keys, then issuer, audience and (Apple) nonce. A first-time user is asked
   for a username, birth date and division before the account is created.
5. The app keeps the tokens in the Keychain or Keystore, attaches the access token to protected
   calls, refreshes it shortly before it expires (one refresh at a time), and on a `401` refreshes
   once and repeats the call.

Account deletion wipes personal fields in one transaction, publishes `AccountDeletedEvent` so the
auth feature removes sign-in methods and revokes sessions, and leaves the row for the worker to
purge after 30 days.

### Gyms and the map

Design in [ADR 0008](adr/0008-maplibre-and-openstreetmap.md) and [ADR 0009](adr/0009-in-memory-map-cache.md).

1. **Import** (run by hand, see `tools/gym-import/README.md`): the API jar with the `gym-import`
   profile downloads one named area from the Overpass API, keeps places where people lift
   (`OsmGymRules`), and upserts them by OSM type and id. Re-running adds nothing twice.
2. **Map**: the app sends its visible rectangle (`GET /gyms?bbox=w,s,e,n`). The API grows it to a
   grid, answers from its in-memory cache or runs a GiST bounding-box query, and returns at most
   200 gyms with `truncated` if there were more. The phone clusters the pins.
3. **Search** (`/gyms/search`) matches partial names and addresses and small typos (trigram
   indexes), ranking nearer gyms first when the app sends the user's position. **Nearby**
   (`/gyms/nearby`) uses `ST_DWithin` on the geography index.
4. **Suggestions and reports** are stored as pending `gym_submissions` (10 a day per user) and
   decided by a moderator on the admin page (Phase 5).

### Lifts and leaderboards

Design in [ADR 0010](adr/0010-sql-leaderboards-from-lifts.md) and [ADR 0011](adr/0011-transactional-outbox.md).

```mermaid
sequenceDiagram
    participant App
    participant API
    participant PG as PostgreSQL
    App->>API: POST /lifts (gym, lift, weight, reps, optional body weight and position)
    API->>PG: one transaction: lift with snapshot + outbox event lift.changed
    API->>PG: after commit, new transaction: recompute this lifter's gym_records row
    API-->>App: 201 lift
    App->>API: GET /gyms/{id}/leaderboard?board=SQUAT (new rank)
    API->>PG: best lift per lifter from lifts, ranked
    Note over API,PG: The worker sweeps any outbox event that did not finish
```

1. **Logging** (`POST /lifts`) checks the weight (per-lift ceiling), reps (1 to 10), that the gym
   is open, the daily limit (20 in 24 hours, under a per-user advisory lock) and that the body weight
   is under 30 days old (the request can record a new one first). The lift stores the lifter's age,
   body weight and division at that moment and always starts Unverified. A position sent with it only
   sets `far_from_gym` (more than 300 m away); it is never stored.
2. **Boards** (`GET /gyms/{id}/leaderboard`) are computed from `lifts` on every read: each lifter's
   best lift matching the filters, ranked by the weight lifted, then reps, then the earlier lift
   (ADR 0020), keyset-paged, with the caller's own row. The open division includes everyone, and
   `myBracket` applies the caller's own bracket. The total board sums each lifter's heaviest squat,
   bench and deadlift. The estimated one-rep max (Epley) is shown for interest only. The Verified
   tier is behind a server flag until Phase 7.
3. **"Beat this"** takes the same filters as the board on screen, finds the leader there, and
   gives the sets that would win: 0.5 kg more for a single, or the leader's weight for one more rep.
4. **Records**: `gym_records` holds each lifter's best per gym, lift and tier, kept by the
   `lift.changed` outbox handler; it answers the gym's record holders and the gyms where a lifter
   holds records. **Stats** (`/users/{username}/lift-stats`) add bests and a progress chart per lift.

### Follows, blocks and the feed

Design in [ADR 0012](adr/0012-follows-and-blocks-in-users.md) and [ADR 0013](adr/0013-feed-built-on-read.md).

1. **Who sees what** is one pure class, `Audience`: a block either way hides each person from the
   other everywhere (404, as if they did not exist), except as a row on gym boards that cannot be
   opened; a public profile shows its activity (lifts, stats, posts, follower lists) to everyone; a
   followers-only one only to accepted followers. Profiles, lifts, stats, lists and the feed all use it.
2. **Follows** (`POST /users/{username}/follow`) take effect at once on a public profile and become a
   request on a followers-only one; the owner accepts or declines, and a declined request cannot be
   sent again for 30 days. Friends are two accepted follows, never stored. Each change writes a
   `follow.changed` outbox event that recounts both people; a nightly job repairs any drift. At most
   200 follows and 50 requests a day.
3. **Blocks** remove follows both ways. Unblocking does not bring them back.
4. **Posts**: a record post is made only when the lifter taps "Post it" after logging, and keeps the
   rank change at that moment; a text post has a body and may name a gym (photo posts were removed in
   Phase 6, ADR 0018). Each post is for everyone or for followers only (ADR 0014); a post for everyone
   names a gym, which is where it shows on Nearby, and only public profiles can make one. Likes and comments write `post.engagement.changed`, whose handler recounts the post.
5. **The feed** is built when read, one SQL statement per page: the newest posts of each followed
   author (or each gym within 25 km, for Nearby, posts for everyone only) are read through an index
   probe and merged, with visibility decided per post in the same statement. Keyset cursors, 20 posts a page.

### Moderation and staff access

Design in [ADR 0015](adr/0015-reports-moderation-and-text-filter.md) and
[ADR 0016](adr/0016-staff-access-and-immediate-revocation.md); how to use it in
[runbooks/moderation.md](runbooks/moderation.md).

1. **Reports** (`POST /reports`): one per reporter and target. A post, comment or lift only by
   someone who can see it; a profile by username, even across a block. Three different reporters
   hide a post or comment until a moderator looks, unless a moderator already kept it.
2. **Hidden, not deleted**: posts and comments have `hidden_at`; banned accounts have `banned_at`.
   Every read that hid deleted accounts also hides these, inside the same SQL that pages. Fake lifts
   are the exception: a moderator's removal deletes them (section 13.10).
3. **The text filter** (`common.text.ContentFilter`) checks posts, comments, usernames, display names,
   bios and lift notes for slurs (whole words, after undoing look-alike characters) and spam (too many
   links, long runs, repeated text).
4. **Staff** are normal accounts with a `staff_members` row, granted only from the command line. They
   sign in at `/admin/` with password plus TOTP code and get a 30-minute staff token, which works only
   on `/api/v1/admin/**`; app tokens never work there. The admin page is static files served by the
   API under its own strict content security policy.
5. **Every token is checked** after its signature by `AccessGate`: the account must still be live and
   unbanned, and a staff token's role must still be held (cached 30 seconds per account, cleared at once
   on a ban). So a ban ends sessions immediately. Every moderator action is audited in the same
   transaction as the change.

### Notifications

Design in [ADR 0017](adr/0017-notifications-and-push-batching.md).

1. **Rows first**: likes, comments, follows, requests, accepted requests, passes on a gym board and
   moderation notices each write a `notifications` row in the transaction that made the change. Taking
   an action back deletes its row. The inbox leaves out actors since blocked, banned or deleted.
2. **Passes** are found in the `lift.changed` handler by comparing the lifter's best before and after
   the refresh, so a repeated event notifies nobody twice.
3. **Pushes** are a separate step in the worker (every minute): per person, switched-off types and
   invisible actors are skipped, a push waits 15 minutes after the last one, at most 5 go out in 24
   hours, and everything waiting becomes one grouped message, sent through Expo's push service after
   commit.

## Repository layout

```
backend/   Spring Boot API and worker (Java 21, Gradle), organized by feature
mobile/    Expo app (TypeScript, Expo Router, TanStack Query)
infra/     Docker Compose files, Caddy config and the deploy script
tools/     api-client/ (app API types), gym-import/ (OpenStreetMap import), loadtest/ (k6)
docs/      PLAN.md, this file, api/openapi.json (the API contract), adr/, runbooks/
.github/   CI workflows and Dependabot
```

## Backend

Packages under `com.liftboard` are features, plus two shared ones:

| Package | Role |
| --- | --- |
| `common` | Error format, request ids, audit log, outbox, the text filter, account-deletion hooks. Depends on no feature |
| `config` | Security rules, CORS, clock, OpenAPI description, settings |
| `system` | The public health endpoint |
| `auth`, `users`, `media` | Accounts, profiles and uploads (Phase 1); follows, requests and blocks (Phase 4) |
| `gyms` | Gyms, the map, search, the OSM import, suggestions and reports (Phase 2) |
| `lifts`, `leaderboard` | Lift logging, boards, records, stats and the outbox handler (Phase 3) |
| `feed` | Posts, likes, comments, the feed tabs and follow suggestions (Phase 4). Follows and blocks are in `users` |
| `moderation` | Reports, moderator actions, the admin page's API (Phase 5) |
| `notifications` | In-app notifications, push devices and switches, push batching (Phase 5) |
| `progress` | Levels, the XP ledger, achievements and the badge showcase (Phase 6, [ADR 0021](adr/0021-levels-xp-and-achievements.md)). Nothing depends on it; it reads other features' tables read-only and listens to their outbox events |
| `training` | The private workout tracker: saved exercises, routines and workouts on a calendar (Phase 6, [ADR 0022](adr/0022-private-workout-tracker.md)). Nothing depends on it and it reads no other feature's tables; who has Premium comes from `common.account.PremiumStatus` |

Inside a feature the layers are `api` (controllers, DTOs), `service` (use cases), `domain`
(entities, rules) and `repository` (database access). `ArchitectureTest` enforces:

- no dependency cycles between features, and `common` knows no feature
- a feature uses another feature only through its `service` or `domain`, never its `api` or `repository`
- controllers call services, not repositories; business logic never touches HTTP types
- entities never appear in the `api` layer (DTOs only)

### A request, step by step

`GET /api/v1/health` from the app:

1. `RequestIdFilter` gives the request an id (logs, `X-Request-Id` header, error bodies).
2. The security filter chain applies the rules in `SecurityConfig`. The default is deny; this path
   is on the short public list. It also adds the hardening headers.
3. `SystemStatusController` calls `SystemStatusService`, which asks `DatabaseProbe` to run `SELECT 1`.
4. Success returns `{"status":"UP","version":"…","serverTime":"…"}`. If the database is
   unreachable, the service throws `ApiException(SERVICE_UNAVAILABLE)`.
5. `GlobalExceptionHandler` turns any exception into the one error format
   ([ADR 0002](adr/0002-api-error-format.md)).

### Database

PostgreSQL is the source of truth. Flyway owns the schema: every change is a new file in
`backend/src/main/resources/db/migration/`, and Hibernate only validates. `V1__init.sql` installs
the PostGIS and pg_trgm extensions. `V2__accounts.sql` adds users, sign-in methods, refresh tokens,
pending signups, one-time codes, body weight, uploads and the append-only audit log (a trigger
rejects updates and deletes). `V3__gyms.sql` adds gyms (latitude and longitude, plus a PostGIS
geography column the database derives from them, with GiST and trigram indexes) and gym submissions.
`V4__lifts_and_leaderboards.sql` adds lifts (with the board index), gym records and the outbox.
`V5__social_and_feed.sql` adds follows, declines, blocks, follow counts on users, posts, comments and
likes, and trigram indexes for people search. `V6__post_audience.sql` adds each post's audience.
`V7__moderation_and_notifications.sql` adds bans, staff members, hidden posts and comments, the
flagged-lift review mark, reports, notifications, push switches, push devices and the push log.
`V8` and `V9` remove photo posts and overhead press. `V10__levels_xp_and_achievements.sql` adds
each lifter's level and time zone, the XP ledger, earned achievements, the showcase, first places
for King of the Hill, and achievement notifications.
Tables arrive with their features.

## API contract

The backend generates an OpenAPI document; a copy is committed at `docs/api/openapi.json` and the
app's types are generated from it. A test fails if the running API and the committed copy differ,
and CI fails if the app's types are stale or a pull request breaks the contract
([ADR 0003](adr/0003-api-contract-and-typed-client.md)).

## Mobile app

```
app/                  Expo Router screens (file name = route)
src/api/              generated types (schema.d.ts), the typed client, the ApiFailure error type
src/features/<name>/  one folder per feature: screens, hooks and their tests
src/components/       shared UI
src/lib/              configuration, query client, keychain storage, form rules, units
src/theme/            colors, spacing, light and dark
```

Server data goes through TanStack Query. Every failed call becomes an `ApiFailure` (`network`,
`timeout` or `api`), so screens handle errors one way. The backend URL comes from
`EXPO_PUBLIC_API_URL`; a release build refuses anything that is not HTTPS.

The map (`GymMap`, the only file that uses MapLibre) needs native code, so the app runs in a
development build, not Expo Go. The signed-in home screen is `/map`; its Feed, bell and Me buttons open
the feed, the notifications (with the unread count) and the profile. Pushes use `expo-notifications`:
the app registers its Expo push token when signed in and removes it before signing out.

## Environments

| | Local | Production |
| --- | --- | --- |
| Start | `docker compose up --build` | `deploy.yml`, manual approval |
| Definition | `infra/docker-compose.local.yml` | `infra/docker-compose.prod.yml` |
| Spring profile | `local` | `prod` (API), `prod,worker` (worker) |
| Database | Container, port bound to 127.0.0.1 | Container, private network, no published port |
| HTTPS | none | Caddy, behind Cloudflare |
| Secrets | none needed | `/opt/liftboard/.env` on the server, root only |

Deployment and rollback are described in [ADR 0004](adr/0004-single-server-deployment.md) and
[runbooks/deploy.md](runbooks/deploy.md).

## Continuous integration

| Workflow | When | What it proves |
| --- | --- | --- |
| `backend.yml` | pull requests, main | Tests on real PostGIS, coverage gate, API contract, image builds and has no known high vulnerabilities |
| `mobile.yml` | pull requests, main | Types, lint, tests, coverage gate, generated types current, production bundle builds |
| `security.yml` | pull requests, main, nightly | No committed secrets, no high static-analysis or dependency findings; nightly ZAP scan |
| `deploy.yml` | by hand | Builds, scans, pushes and deploys the image, with rollback |
