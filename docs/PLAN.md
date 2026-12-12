# LiftBoard Build Plan for Claude Code

Nov 11, 2026

## 1. Product overview and rules for Claude Code

LiftBoard (working name) is a mobile app where lifters log their lifts at real gyms and compete on a per-gym leaderboard. The headline feature is a map of nearby gyms; tapping a gym opens its record board for squat, bench press and deadlift, filterable by age group, weight class and gender (section 17).

**How to use this document.** Save it as `docs/PLAN.md` in a new repo, then tell Claude Code to read it and build one phase at a time (section 10 has a prompt per phase). Do not let it start a phase until the previous phase's definition of done passes in CI.

**Later additions that win over earlier sections.** Section 12 (low-cost hosting), section 13 (secure lift videos) and section 14 (following and friends) were added after sections 2 to 11. Where they conflict, sections 12 to 14 are correct. In short: no AWS or Terraform, PostgreSQL-only leaderboards at launch, Cloudflare R2 for media, a quarantine-and-review pipeline for every video, and follows with private-profile requests and derived friends. Video is built last, in Phase 7, after the app has been released without it. Subscriptions come right after in Phase 8 (section 15) and control who can verify lifts. Until then every lift is unverified, and the app shows only the Unverified board. The "pending" lift state from section 5.4 is dropped in favor of the two boards in section 13.10. Section 16 (decided 2026-12-02) wins over everything before it on uploads: lift videos are the only upload, for Premium subscribers only (invited testers in Phase 7); photo posts are removed, and profile pictures are off until after launch. Section 18 (decided 2026-12-06) adds levels, XP and achievements with badges, built in Phase 6.

**Working agreements for Claude Code (also copy into `CLAUDE.md`):**

- Every feature ships with tests in the same commit. No feature is done without them.
- Never disable a security check, lint rule or test to make something pass. Fix the cause.
- No secrets in the repo, ever. Use `.env.example` with placeholders and a secrets manager in deployed environments.
- Conventional Commits, small PRs, one concern each.
- Record every significant technical decision as a short ADR in `docs/adr/` (context, decision, consequences).
- Ask before adding a paid service or a dependency that is not in section 2.
- Public methods get Javadoc or TSDoc. Every folder with more than three files gets a short `README.md` saying what lives there.

**MVP scope (build this):**

- Sign up, log in, profile (username, photo, bio, age, height, weight, gender, lift stats)
- Gym map with search and "gyms near me"
- Per-gym leaderboards by lift and bracket
- Log a lift at a gym (video proof comes last, in Phase 7)
- Feed: post a record, like, comment, follow
- Reporting, blocking and account deletion (App Store requires these for apps with user content)

**Not in the MVP (v2):** workout programming, live friend tracking, payments or subscriptions, gym-owner dashboards, Android-only features, in-app messaging, weekly challenges.

**Core loop to optimize for:** open app, see a nearby gym's board, see the number to beat, log a lift, see your rank move, post it.

## 2. Tech stack

One mobile codebase for iOS and Android, a Java backend, and PostgreSQL with PostGIS for the geospatial work. Each choice below is the default; Claude Code should write an ADR if it deviates.

| Layer | Choice | Why |
| --- | --- | --- |
| Mobile app | React Native with Expo (TypeScript, Expo Router, EAS Build) | You already know React; one codebase ships to both stores |
| Mobile state and data | TanStack Query for server data, Zustand for local state | Caching, retries and pagination come built in |
| Map | Mapbox via `@rnmapbox/maps` | Native clustering and styling; needs an Expo dev build, not Expo Go |
| Gym data | OpenStreetMap extract (`leisure=fitness_centre`) imported into our own table | Free to store and query; Google Places terms restrict storing its data. Show the OSM attribution |
| Backend | Java 21, Spring Boot 3, Spring Security, Spring Data JPA, Flyway | Mature, strongly typed, strong security defaults |
| Database | PostgreSQL 16 with PostGIS | Radius and bounding-box queries with spatial indexes |
| Cache and leaderboards | PostgreSQL first, Redis (sorted sets) later | O(log n) rank updates and range reads |
| Media storage | Cloudflare R2 (S3-compatible, no egress fees), uploaded through pre-signed URLs | Files never pass through the API servers |
| Auth | Spring Security, JWT access tokens, rotating refresh tokens, Argon2id password hashes, Sign in with Apple and Google | Apple requires Sign in with Apple if any other social login is offered |
| API contract | OpenAPI 3 generated from the backend; typed TypeScript client generated from it | Mobile and backend cannot drift apart |
| Infrastructure | One small VPS running Docker Compose behind Cloudflare's free plan (section 12) | Reproducible setup from files in the repo |
| Observability | Sentry free plan and structured logs | Traces, errors and latency per endpoint |
| Push and email | Expo push notifications (APNs and FCM), an email provider with a free tier | Likes, comments, and broken-record alerts |

One decision to revisit in an ADR before Phase 2: building auth in-house with Spring Security versus a managed identity provider such as Cognito or Auth0. In-house costs nothing but puts the whole security burden on your tests and reviews. A managed provider costs money per user and removes most of that burden.

```mermaid
flowchart LR
    Mapbox["Mapbox<br/>map tiles"] --> Mobile
    Mobile["Mobile app<br/>React Native with Expo"] -->|HTTPS| API
    Admin["Admin web page<br/>moderators only"] --> API
    subgraph Server["One small server: Docker Compose behind Cloudflare"]
        API["Spring Boot API<br/>auth, users, gyms, lifts,<br/>leaderboard, feed,<br/>moderation, notifications"]
        Worker["Background worker<br/>reads outbox, updates boards,<br/>sends push, processes media"]
        PG[("PostgreSQL + PostGIS<br/>source of truth")]
        Redis[("Redis, optional later<br/>leaderboards, map cache")]
    end
    R2[("Cloudflare R2<br/>photos and videos")]
    API --> PG
    API -.-> Redis
    API -->|outbox events| Worker
    Worker -.-> Redis
    Worker --> R2
```

Photos and videos upload straight to Cloudflare R2 through short-lived signed URLs, so the API never carries the file; the worker then checks and converts them.

## 3. Repository structure

A single monorepo, organized by feature rather than by technical layer, so a new developer can open one folder and see everything about, say, leaderboards.

```
liftboard/
├── CLAUDE.md                  # working agreements for Claude Code
├── README.md                  # what the project is, how to run it in 5 minutes
├── docs/
│   ├── PLAN.md                # this document
│   ├── architecture.md        # diagrams and request flows
│   ├── security.md            # threat model and controls
│   ├── adr/                   # one file per technical decision
│   └── runbooks/              # incident response, restore from backup
├── backend/                   # Java 21, Spring Boot, Gradle
│   └── src/main/java/com/liftboard/
│       ├── common/            # errors, pagination, clock, ids, validation
│       ├── config/            # security, redis, cors, rate limits
│       ├── auth/              # signup, login, tokens, social login
│       ├── users/             # profiles, body stats, privacy settings
│       ├── gyms/              # gym search, map queries, OSM import
│       ├── lifts/             # lift logging, verification, personal records
│       ├── leaderboard/       # brackets, redis ranking, rebuild jobs
│       ├── feed/              # posts, likes, comments, follows
│       ├── media/             # pre-signed uploads, image checks
│       ├── moderation/        # reports, blocks, admin actions
│       └── notifications/
│           # each feature folder holds: api/ (controllers, DTOs),
│           # domain/ (entities, rules), service/, repository/
│   └── src/main/resources/db/migration/   # Flyway SQL, V1__init.sql ...
│   └── src/test/java/...                  # mirrors main, plus integration/
├── mobile/                    # Expo app, TypeScript
│   ├── app/                   # Expo Router screens (map, gym/[id], feed, profile)
│   └── src/
│       ├── api/               # generated client + query hooks
│       ├── features/          # map, leaderboard, lifts, feed, profile, auth
│       ├── components/        # shared UI
│       ├── lib/               # secure storage, date, units, logging
│       └── theme/
├── infra/terraform/           # modules: network, database, cache, storage, app
├── tools/                     # gym import script, seed data generator, load tests (k6)
└── .github/workflows/         # backend.yml, mobile.yml, security.yml, deploy.yml
```

**Conventions:** controllers hold no business logic; services do not touch HTTP types; entities are never returned from the API, only DTOs; every table change is a new Flyway migration, never an edit to an old one. Architecture rules (for example, `feed` may not import from `leaderboard` internals) are enforced by ArchUnit tests so the structure cannot rot.

## 4. Data model

PostgreSQL is the source of truth; Redis only holds rankings that can be rebuilt from it. All primary keys are UUIDv7 (time-ordered, so indexes stay compact). All weights are stored in kilograms and converted for display. Each table is a Flyway migration with foreign keys and check constraints.

| Table | Key columns | Indexes and constraints |
| --- | --- | --- |
| `users` | id, email, username, display\_name, bio, avatar\_key, birth\_date, division (men / women / open), height\_cm, unit\_pref, profile\_visibility, email\_verified\_at, deleted\_at | Unique on lower(email) and lower(username); username 3-20 chars, letters, digits, underscore; birth\_date must make the user at least 18 |
| `auth_identities` | user\_id, provider (password, apple, google), provider\_subject, password\_hash | Unique (provider, provider\_subject); Argon2id hashes only |
| `refresh_tokens` | id, user\_id, family\_id, token\_hash, expires\_at, revoked\_at, device\_info | Index on token\_hash and family\_id; store only the hash |
| `body_weight_log` | user\_id, weight\_kg, recorded\_at | Index (user\_id, recorded\_at desc); weight 25-350 kg |
| `gyms` | id, osm\_id, name, address, location (PostGIS geography point), source, status | GiST index on location; unique osm\_id; trigram index on name for search |
| `lifts` | id, user\_id, gym\_id, lift\_type (squat, bench, deadlift, ohp), weight\_kg, reps, e1rm\_kg, bodyweight\_kg\_at\_lift, age\_at\_lift, division\_at\_lift, video\_key, verification\_status, performed\_at | Index (gym\_id, lift\_type, e1rm\_kg desc); index (user\_id, performed\_at desc); reps 1-10; weight within sane per-lift ceiling |
| `gym_records` | gym\_id, lift\_type, user\_id, best\_lift\_id, best\_e1rm\_kg | Primary key (gym\_id, lift\_type, user\_id): one best row per lifter per gym per lift |
| `posts` | id, user\_id, kind (record, text), lift\_id, body, media\_key, like\_count, comment\_count, created\_at | Index (created\_at desc, id desc); index (user\_id, created\_at desc, id desc) |
| `comments` | id, post\_id, user\_id, body, created\_at, deleted\_at | Index (post\_id, created\_at, id); body max 1,000 chars |
| `likes` | post\_id, user\_id, created\_at | Primary key (post\_id, user\_id), so a double-like is impossible |
| `follows` | follower\_id, followee\_id, created\_at | Primary key (follower\_id, followee\_id); index on followee\_id |
| `blocks` | blocker\_id, blocked\_id | Primary key pair; checked on every feed, comment and profile read |
| `reports` | id, reporter\_id, target\_type, target\_id, reason, status, created\_at | Index (status, created\_at) for the moderation queue |
| `push_tokens`, `notifications` | user\_id, token or payload, read\_at | Index (user\_id, created\_at desc) |
| `audit_log` | actor\_id, action, target, ip\_hash, created\_at | Append-only; no update or delete grants |

**Design decisions to keep:**

- **Snapshot at lift time.** Each lift stores the lifter's age, bodyweight and division when it was performed. Records stay valid when someone ages up or changes weight class, and the leaderboard never has to recompute history.
- **Private by default for body data.** Birth date, exact weight and height are never returned to other users. Others see only the age group (for example 25-29) and weight class (for example 83 kg) on a leaderboard row.
- **Soft delete, then purge.** Deleting an account anonymizes it immediately and a scheduled job hard-deletes its data and media within 30 days.
- **Division, not gender.** Leaderboards use three divisions (men, women, open) chosen by the user, which matches how lifting federations run categories and avoids collecting more than needed.

## 5. Feature specifications

All endpoints live under `/api/v1`, return JSON, use cursor pagination, and require a valid access token unless marked public.

**5.1 Accounts and profiles**

- Sign up with email and password, Apple, or Google. Email verification is required before logging a lift or posting.
- Users must confirm they are 18 or older at signup. This keeps child-privacy law (COPPA and similar) out of scope for launch.
- Profile shows avatar, username, bio, age group, weight class, and lift stats: best of each lift overall, gyms where they hold records, and a progress chart per lift.
- Settings: units (kg or lb), profile visibility (public or followers only), hide body stats, download my data, delete my account.
- Avatars are cropped to a square on the device, re-encoded on the server (strips location metadata), and served through the CDN.

**5.2 Gym map**

- The map opens on the user's location (with permission) and shows gyms in the visible area. Pins cluster when zoomed out. Tapping a pin opens a bottom sheet with the gym name, the top lifter per lift, and a button to open the full board.
- Endpoint `GET /gyms?bbox=west,south,east,north&zoom=` returns gyms inside the box, capped at 200, with the current record holder per lift attached.
- Search by name or address. Users can suggest a missing gym or report a closed one; a moderator approves it.
- Gyms are seeded from an OpenStreetMap import script in `tools/` that can be re-run safely to refresh data.

**5.3 Leaderboards**

- Each gym has one board per lift: squat, bench press, deadlift. A fourth "total" board adds the three (section 17 removed overhead press).
- Filters: division (men, women, open), age group (18-24, 25-29, 30-34 and so on in 5-year steps, 60+), weight class (federation-style steps, in kg), and time range (all time, this year, this month).
- Ranking metric is the weight lifted, then reps (section 17; this plan first ranked by estimated one-rep max). Each row shows the real weight and reps, and a toggle switches to "1-rep sets only".
- A "Beat this" card shows the exact number the signed-in user needs to take first place in their own bracket.
- When someone is passed, they get a push notification. Notifications are batched so nobody gets more than a few a day.
- `GET /gyms/{id}/leaderboard?lift=&division=&ageGroup=&weightClass=&range=&cursor=`

**5.4 Logging a lift**

- Form: gym, lift, weight, reps, optional video, optional note. The app pre-selects the nearest gym.
- Server-side checks: weight and reps inside sane ranges, no more than 20 lifts per user per day, and the lifter's current bodyweight must be less than 30 days old.
- Location check: the app sends the phone's coordinates and the server flags lifts logged more than 300 m from the gym. This is a soft signal only, since a phone can fake its location.
- **Verification tiers.** Every gym has two boards per lift, Verified and Unverified (full rules in section 13.10). A new lift starts on the Unverified board with a grey tag. Once its video is approved it moves to the Verified board and gets a green check.
- Videos follow the secure upload and review pipeline in section 13.

**5.5 Feed**

- Posts are either a record post (auto-generated from a lift, showing old rank, new rank and the gym) or a text post. (Photo posts were built in Phase 4 and are removed at the start of Phase 6, and profile pictures are switched off until after launch; see section 16.)
- Two tabs: Following and Nearby (posts from gyms within 25 km). Both load 20 posts per page using a cursor, newest first.
- Likes toggle and comments are one level deep in the MVP. Both update counts through a background job, so the UI shows the change instantly.
- Blocked users never appear anywhere. Deleting a post removes its comments and likes.

**5.6 Moderation and safety**

- Report button on every post, comment, profile and lift. Block button on every profile.
- A small admin web page (role-protected, separate from the mobile app) lists reports, lets a moderator hide content, ban a user, or approve or reject a pending lift. Every action is written to `audit_log`.
- Basic text filtering for slurs and spam on posts, comments and usernames. A 24-hour response target for reports is a requirement for App Store approval of apps with user content.

**5.7 Key endpoints**

| Method and path | Purpose |
| --- | --- |
| `POST /auth/signup`, `/auth/login`, `/auth/refresh`, `/auth/logout` | Account and session lifecycle |
| `GET /users/{username}`, `PATCH /users/me`, `DELETE /users/me` | Profile read, edit, account deletion |
| `GET /gyms`, `GET /gyms/{id}` | Map query and gym detail |
| `GET /gyms/{id}/leaderboard` | Filtered board with the viewer's own rank |
| `POST /lifts`, `GET /users/{id}/lifts` | Log a lift, lift history |
| `POST /media/upload-url` | Pre-signed upload for avatars, photos, videos |
| `GET /feed?tab=following`, `POST /posts`, `POST /posts/{id}/like`, `POST /posts/{id}/comments` | Feed |
| `POST /reports`, `POST /users/{id}/block` | Safety |

## 6. Algorithms and performance

The rule for every feature: pick the data structure first, then write the code. Targets below are goals to verify with the k6 load tests in section 8, not promises.

**6.1 Map query: spatial index, not a table scan.** Use PostGIS with a GiST index on `gyms.location`. The map sends its visible rectangle; the query uses the bounding-box operator `&&`, which walks the index in O(log n + k) for k results. Radius search ("within 10 km") uses `ST_DWithin` on the same index. Results are capped at 200 and cached in Redis for 5 minutes by a rounded rectangle key, so a thousand people panning the same city share one database hit. Clustering is done on the phone.

**6.2 Leaderboards: Redis sorted sets.** Ranking is the textbook use of a sorted set: insert and rank lookup are O(log n), reading the top 50 is O(log n + 50). One set exists per gym, lift and filter combination:

```
lb:{gymId}:{lift}:{division|any}:{ageGroup|any}:{weightClass|any}   member = userId, score = e1RM
```

A lifter in the women's division, age group 25-29, weight class 63 kg writes to 2 x 2 x 2 = 8 sets (each filter either its value or `any`), pipelined in one round trip. Month and year boards are read from PostgreSQL through the `(gym_id, lift_type, e1rm_kg desc)` index and cached for 60 seconds. If Redis is empty or down, the API falls back to the SQL query, and a nightly job rebuilds every set from PostgreSQL.

```java
/** Updates every board a lift belongs to. ZADD with GT only replaces a score if the new one is higher. */
public void recordLift(Lift lift) {
    List<String> keys = BoardKeys.allFor(lift);   // the 8 filter combinations
    redis.executePipelined((RedisCallback<Object>) conn -> {
        for (String key : keys) {
            conn.zSetCommands().zAdd(
                key.getBytes(UTF_8),
                lift.e1rmKg().doubleValue(),
                lift.userId().toString().getBytes(UTF_8),
                RedisZSetCommands.ZAddArgs.empty().gt());
        }
        return null;
    });
}
```

**6.3 Strength math and brackets as pure functions.** No database, no framework, so they are easy to test exhaustively.

```java
public final class Strength {
    /** Epley estimate. A single rep is the lifted weight itself. */
    public static BigDecimal estimateOneRepMax(BigDecimal weightKg, int reps) {
        if (reps < 1 || reps > 10) throw new IllegalArgumentException("reps must be 1-10");
        if (reps == 1) return weightKg;
        return weightKg.multiply(BigDecimal.ONE.add(BigDecimal.valueOf(reps).divide(BigDecimal.valueOf(30), 4, RoundingMode.HALF_UP)))
                       .setScale(2, RoundingMode.HALF_UP);
    }
}

public final class Brackets {
    /** 18-24, 25-29, ... 55-59, then 60+. */
    public static String ageGroup(int age) {
        if (age < 18) throw new IllegalArgumentException("under 18");
        if (age < 25) return "18-24";
        if (age >= 60) return "60+";
        int low = 25 + ((age - 25) / 5) * 5;
        return low + "-" + (low + 4);
    }
}
```

Weight classes use a fixed threshold list per division (for example men: 59, 66, 74, 83, 93, 105, 120, 120+ kg) held in one config class, so a change is a one-line edit with a test.

**6.4 Feed: keyset pagination, never OFFSET.** `OFFSET 10000` makes the database read and discard 10,000 rows. Keyset pagination remembers where the last page ended and uses the index to jump there, so page 500 costs the same as page 1:

```sql
SELECT * FROM posts
WHERE user_id IN (SELECT followee_id FROM follows WHERE follower_id = :me)
  AND (created_at, id) < (:cursorTime, :cursorId)
ORDER BY created_at DESC, id DESC
LIMIT 21;   -- 20 rows plus one to know if there is a next page
```

The cursor is an opaque, signed token holding `(created_at, id)`. For the MVP the Following feed is built when read (a join on `follows`). If a user follows thousands of accounts and latency passes 300 ms, switch to writing new posts into each follower's Redis list at post time; the ADR for this decision should be written now and acted on later.

**6.5 Avoid the N+1 query trap.** Loading a page of posts must take a fixed number of queries (posts, then one batched query each for authors, "liked by me", and gym names), never one per post. An integration test asserts the query count for each list endpoint using Hibernate statistics.

**6.6 Reliable background work with a transactional outbox.** When a lift is saved, the same database transaction also writes a row to `outbox_events`. A scheduled worker reads unsent events and updates Redis, creates notifications and refreshes counts, marking each done. If the server crashes after the commit, nothing is lost and nothing runs twice, because handlers are idempotent. This gives the reliability of a message queue without running one.

**6.7 Performance targets.**

| Endpoint | Target p95 latency | How it gets there |
| --- | --- | --- |
| Map query | 150 ms | GiST index, Redis cache by area |
| Leaderboard page | 100 ms | Redis sorted set, one round trip |
| Feed page | 250 ms | Keyset pagination, batched loads |
| Log a lift | 300 ms | One transaction, Redis update after commit |

## 7. Security and privacy requirements

The app stores birth dates, body weight, location and videos of real people, so security is a feature, not a phase. The targets are the OWASP API Security Top 10, OWASP ASVS Level 2 for the backend and OWASP MASVS Level 1 for the mobile app. Claude Code should write `docs/security.md` first (assets, who might attack them, and how each risk is handled) and keep it current.

**Authentication and sessions**

- Passwords hashed with Argon2id (Spring Security's `Argon2PasswordEncoder`), minimum 10 characters, checked against a breached-password list. Never log or return a hash.
- Access tokens last 15 minutes. Refresh tokens last 30 days, are random 256-bit values stored only as a hash, rotate on every use, and belong to a family: reusing an old one revokes the whole family (theft detection).
- Login, signup, password reset and token refresh are rate limited per IP and per account, with exponential back-off after failures. Responses never reveal whether an email exists.
- Email verification and password reset use single-use, 15-minute tokens.
- On the phone, tokens live in the iOS Keychain and Android Keystore through `expo-secure-store`, never in plain storage or logs.

**Authorization**

- Deny by default. Every endpoint states who may call it.
- The most common API flaw is acting on someone else's object by changing an ID. Every read and write of a user-owned object checks ownership in the service layer, and each such endpoint has a test that logs in as user B and tries to touch user A's data.
- Admin and moderator roles are separate from normal users, require a second factor, and are limited to the admin web page.

**Input and output**

- Validate every request body with Bean Validation, with explicit maximum lengths. Reject unknown fields.
- Use parameterized queries only; no string-built SQL.
- Return DTOs, never entities, so a new database column can never leak by accident.
- Error responses use one format and never include stack traces or SQL.
- Strip HTML from text fields and encode on output.

**Uploads and media**

- Pre-signed upload URLs expire in 5 minutes, are limited to one object key, and enforce content type and size.
- Images are re-encoded server-side, which removes hidden data and GPS metadata. Videos are transcoded in a sandboxed worker. Files are scanned before they become visible.
- The storage bucket is private. Everything is served through signed CDN URLs.

**Data protection and privacy**

- TLS 1.2+ everywhere, HSTS, encryption at rest for the database, cache and bucket.
- Collect the minimum: birth date and body weight are used for brackets and never shown to others.
- Account deletion and data export work from inside the app (the App Store requires deletion). A scheduled job purges deleted accounts and their media within 30 days.
- Logs contain user IDs, never emails, tokens or body stats. IP addresses in the audit log are hashed.
- Write the privacy policy and terms before submission. The policy must match what the app collects, because the App Store privacy labels have to match it.

**Infrastructure and supply chain**

- Secrets in GitHub Actions secrets and a root-only environment file on the server, never in the repo, and rotated whenever someone with access leaves. The database is not reachable from the internet.
- Cloudflare's free plan in front of the API for DDoS protection, TLS and basic rate rules. Security headers set on every response. CORS limited to known origins.
- Dependabot or Renovate for updates. CI fails on known critical vulnerabilities (OWASP Dependency-Check, `npm audit`, Trivy for container images), on secrets found in commits (gitleaks), and on static-analysis findings (Semgrep, CodeQL).
- Daily encrypted database backups copied to a separate R2 bucket, and a restore tested once a quarter and written up in `docs/runbooks/`.

**Mobile-specific**

- No secrets in the app bundle. Only the public map token and API base URL are embedded, and the map token is restricted to the app's bundle ID.
- Jailbreak and root detection is optional and low priority. Certificate pinning is worth adding in a later release only if the team can handle the rotation risk.

## 8. Testing strategy

Most tests are fast and cheap; a few slow ones cover whole journeys. Every pull request must pass all of them, and CI blocks merging on any failure.

| Layer | Tools | What it proves | Merge gate |
| --- | --- | --- | --- |
| Unit | JUnit 5, AssertJ; Jest | Brackets, e1RM math, validation and business rules, including edge ages and weights | 85% line coverage on `domain/` and `service/` |
| Integration (backend) | Spring Boot Test with Testcontainers running real PostgreSQL with PostGIS and real Redis | Migrations apply, spatial queries return the right gyms, rankings match SQL, transactions roll back | All pass; no mocks for the database |
| API contract | OpenAPI diff check; Spring REST Docs or Schemathesis | The API matches its published contract and does not break old app versions | No breaking diff without a version bump |
| Authorization | JUnit with two or more test users | User B can never read, edit or delete user A's data; blocked users are invisible; private profiles stay private | Every owned-object endpoint has a test |
| Architecture | ArchUnit | Package rules, no entities in controllers, no cycles between features | All pass |
| Mobile unit and component | Jest, React Native Testing Library | Screens render each state (loading, empty, error, data); unit conversion | 80% on `features/` |
| End-to-end | Maestro on iOS and Android simulators | Sign up, log a lift, see the rank change, post, like, comment, delete account | Smoke flow on every PR, full flow nightly |
| Security scanning | Semgrep, CodeQL, OWASP Dependency-Check, `npm audit`, Trivy, gitleaks | No known critical vulnerabilities or committed secrets | Zero critical or high findings |
| Dynamic security | OWASP ZAP against a staging deployment | Common web flaws in the running API | Nightly; findings triaged within a week |
| Load | k6 scripts in `tools/loadtest/` with seeded data (500 gyms, 100,000 users, 1,000,000 lifts) | Section 6.7 latency targets hold; no N+1 regressions | Weekly and before each release |
| Abuse and failure | Rate-limit tests, Redis-down and database-slow tests | The app degrades safely: leaderboards fall back to SQL, errors stay generic | Run before each release |

An authorization test looks like this, and the same shape is repeated for every endpoint that touches user data:

```java
@Test
void userCannotDeleteAnotherUsersLift() throws Exception {
    Lift aliceLift = fixtures.liftFor(alice);

    mockMvc.perform(delete("/api/v1/lifts/{id}", aliceLift.id())
                .header("Authorization", bearer(bob)))
           .andExpect(status().isNotFound());   // 404, so existence is not revealed

    assertThat(liftRepository.existsById(aliceLift.id())).isTrue();
}
```

**Test data.** A seed generator in `tools/` creates realistic gyms, users and lifts (including awkward cases: a lifter who turns 25 tomorrow, a tie at first place, a deleted user on a board). The same data feeds local development, staging, and load tests.

**Be honest about what tests cannot do.** Automated tests prove the code does what the spec says. They do not prove the spec found every attack. Before launch, pay for an independent penetration test of the API and the mobile app (section 11).

## 9. CI/CD, infrastructure and store readiness

**Environments.** Two, both started from the same Docker Compose files: local (on your machine) and prod (one small server, deployed by a manual approval). Security scans and load tests run against a throwaway copy of the stack. No one edits production by hand.

**Pipelines (GitHub Actions).**

- `backend.yml`: build, unit and integration tests, coverage gate, container build, Trivy scan.
- `mobile.yml`: type check, lint, Jest, Maestro smoke test, EAS preview build.
- `security.yml`: CodeQL, Semgrep, gitleaks, dependency audits, nightly ZAP.
- `deploy.yml`: build and push the container image, then deploy over SSH with automatic rollback if the health check fails; Flyway migrations run before the new version starts. Migrations must be backward compatible so the previous app version keeps working during a rollout.

**Operations.** Health and readiness endpoints, structured JSON logs, traces through OpenTelemetry, Sentry in both apps, alerts on error rate, p95 latency, queue lag and database connections. Runbooks in `docs/runbooks/` for an outage, a leaked secret, and a database restore.

**Store readiness checklist (Apple App Store and Google Play).**

- [ ] Apple Developer Program and Google Play Console accounts created, under a business entity if possible
- [ ] Privacy policy and terms of service published at public URLs; App Store privacy labels and Play data-safety form match the real data collected
- [ ] Sign in with Apple offered, because Google sign-in is offered
- [ ] In-app account deletion works end to end
- [ ] User-content safeguards in place and demonstrable to reviewers: report, block, filtering, a published contact, and a 24-hour moderation process
- [ ] Location permission text explains exactly why it is needed; the app still works with it denied (manual gym search)
- [ ] Review account with demo data supplied in the review notes
- [ ] Health disclaimer: the app is for tracking and motivation, not medical or training advice
- [ ] Map attribution for OpenStreetMap and Mapbox shown in the map screen
- [ ] Crash-free sessions above 99.5% in TestFlight and internal testing before public release
- [ ] Support email and a one-page help site

**Launch approach.** Release first to one metro area with a TestFlight beta, because a leaderboard with no entries is empty and a map with no records is not motivating (see section 11).

## 10. Build phases and prompts

Give Claude Code one phase at a time. Start each session with: *"Read CLAUDE.md and docs/PLAN.md. We are on Phase N. Do only that phase."* Review the diff and CI results before starting the next phase. Rough effort assumes Claude Code does the writing and you review and test on a real phone; plan on weeks per phase, not days, for the review and fix cycles.

**Phase 0: Foundations**

> Create the monorepo from section 3 with empty feature packages, Gradle and Expo projects, `CLAUDE.md`, `README.md`, ADR template, `.env.example`, Docker Compose for local PostgreSQL with PostGIS and Redis, and the GitHub Actions workflows from section 9 running on empty tests. Add the Spring Boot health endpoint, Flyway with a first migration, OpenAPI generation, the shared error format, and ArchUnit rules. Docker Compose files and a deploy script for one small server, as described in section 12.

Done when: a fresh clone runs the whole stack with one command, CI is green, and the mobile app shows a screen that calls the health endpoint.

**Phase 1: Accounts and profiles**

> Build `auth`, `users` and `media` per sections 4, 5.1 and 7: signup, login, refresh-token rotation with reuse detection, email verification, password reset, Sign in with Apple and Google, profile edit, avatar upload, units, privacy settings, account deletion and data export. Write `docs/security.md` first. Include the authorization and rate-limit tests. Build the matching mobile screens with Keychain token storage.

Done when: every auth test passes including token theft and brute-force cases, and a new user can sign up and edit a profile on a real phone.

**Phase 2: Gyms and map**

> Build `gyms` per sections 5.2 and 6.1: the OSM import tool, the PostGIS bounding-box and radius queries, search, Redis area cache, and gym suggestion and report. Build the Mapbox screen with clustering, a bottom sheet, and a manual search fallback when location is denied.

Done when: the map loads a seeded metro area in under 150 ms at p95 in the load test and the import can be re-run without duplicates.

**Phase 3: Lifts and leaderboards**

> Build `lifts` and `leaderboard` per sections 5.3, 5.4 and 6.2 to 6.6: lift logging with validation and snapshots, the pure `Strength` and `Brackets` classes with exhaustive unit tests, the SQL leaderboard behind a LeaderboardStore interface (a Redis version comes later, per section 12), the transactional outbox, and the Verified and Unverified boards from section 13.10: build the data model, endpoints and board queries for both now, but keep the Verified tab behind a feature flag so the app shows only the Unverified board until Phase 7. Mobile: gym board with filters, "Beat this" card, lift logging form, personal stats.

Done when: leaderboard results match a direct SQL ranking on the 1,000,000-lift seed data and the p95 targets hold.

**Phase 4: Feed and social**

> Build `feed` per sections 5.5 and 6.4 to 6.5: record posts generated from lifts, text and photo posts, likes, one-level comments, follows, follow requests and friends per section 14, Following and Nearby tabs with keyset pagination, and block filtering everywhere. Add the query-count assertions for N+1.

Done when: a blocked user is invisible in every endpoint (tested) and the feed p95 is under 250 ms on seeded data.

**Phase 5: Moderation and notifications**

> Build `moderation` and `notifications` per sections 5.3 and 5.6: reports, the admin web page with role and second-factor protection, review of flagged lifts, bans, the audit log, text filtering, push notifications with batching and per-type settings.

Done when: every moderator action appears in the audit log and a banned user's sessions are revoked immediately.

**Phase 6: Hardening and release**

> First, per section 16.1: remove photo posts and switch profile picture uploads off. Build levels, XP and achievements per section 18 (added 2026-12-06). Then run the full test suite and the weekly load test. Fix every finding from Semgrep, CodeQL, ZAP and dependency scans. Complete the store checklist in section 9, the privacy policy draft, the runbooks, and the production deployment from section 12. Produce a release report listing coverage, p95 latencies, open risks, and anything that deviated from this plan.

Done when: the penetration test from section 11 has no open high findings and the TestFlight build passes the crash-free threshold.

**Phase 7: Lift videos (built last, after the app is released without them)**

> Build the video feature from section 13 behind a feature flag. Add the `videos` and `user_trust` migrations and `lifts.video_id`. Build the quarantine and media buckets, pre-signed uploads, the sandboxed ffmpeg worker, the Python scoring service, the `decide` function with thresholds in config, the admin review queue, video reports, visibility settings and cleanup on account deletion. Only invited testers can upload (`verification.policy=TESTERS_ONLY`, section 16.2), and every video goes to human review. Apply for a hash-matching service for known abuse material; until it is in place no video is auto-approved. Then turn on the Verified tab and the verification rules from section 13.10, so a lift moves to the Verified board when its video is approved. Mobile: record or pick a video on the lift form, upload progress, a status on the lift (processing, in review, approved), and videos on profiles and gym board rows.

Done when: every test in section 13.9 passes, a wrong-type, oversized or too-long file is rejected before it reaches the worker, a pending video is invisible to everyone except its owner and moderators, and the model-quality bar on the labeled test set is met.

**Phase 8: Subscription**

> Build the subscription feature from section 15. Add the `subscriptions` and `billing_events` migrations, the `verification.policy` setting with its two modes (section 16.2) and the `mayUploadVerificationVideo` rule, the entitlement, sync and webhook endpoints with signature checks and idempotency, and the lapse and refund rules. Write the billing ADR first. Mobile: the paywall shown when someone taps Verify on a lift, purchase and restore flows, and an entitlement status screen. Ship with the policy still on `TESTERS_ONLY`, then switch it to `PAID_ONLY` on the server.

Done when: every test in section 15.8 passes, sandbox purchases for both stores update entitlement through the webhooks, and switching the policy changes who can upload without an app release.

## 11. What Claude Code cannot do for you

Claude Code can write this app and its tests. These items need a person, and some of them decide whether the app succeeds.

- **Independent security review.** A thorough test suite shows the code matches the spec, not that the spec is complete. Hire a penetration tester for the API and the mobile app before launch and fix what they find. This is the single best protection for people's data.
- **Legal review.** You will hold birth dates, body weight, location and videos. Privacy laws (CCPA, GDPR if you have EU users) and consumer-health-data laws such as Washington's My Health My Data Act may apply to body measurements. Have a lawyer check the privacy policy, terms of service, and whether to form an LLC before collecting real user data.
- **The empty-leaderboard problem.** A board with no names is not motivating. Plan to launch in one metro area, start with a few gyms and lifting communities, and let the first person at each gym be the record holder. Do not create fake users to fill boards; it will be found out and it breaks trust.
- **Cheating and moderation.** Verification quality depends on people reviewing videos. At small scale that is you; at larger scale it is a cost. Decide early how many reviewers you can support.
- **Injury risk.** Ranking by estimated one-rep max from sets of 1-10 reps lets people compete without testing true maxes, which is safer than a heaviest-single board. Keep the "not training advice" disclaimer and consider a short safety tip when someone logs a large jump.
- **Gym data quality.** OpenStreetMap coverage varies by area. Expect missing gyms and some mislabeled ones; the suggestion and report flow handles this over time.
- **Running costs.** Video storage and transcoding will be the largest variable cost. Cap video length, set a retention period, and watch the storage and server bills from the first week. Mapbox, Cloudflare and hosting prices change, so check current pricing before committing.
- **Revenue model.** "Sell on the app store" can mean a paid download, a free app with a subscription, or free with ads. Apple takes a 15% to 30% commission on in-app purchases. The MVP in this plan is free; decide before Phase 6 whether to add subscriptions.

**Decisions for you before starting Phase 0**

- [ ] App name and domain (check the App Store and Play Store for conflicts)
- [x] Ranking metric: the weight lifted, then reps (decided 2026-12-03, section 17)
- [x] Lifts in the MVP: squat, bench and deadlift (decided 2026-12-03, section 17)
- [ ] Minimum age: 18+ (default, simplest legally)
- [ ] Auth: in-house with Spring Security (default) or a managed provider
- [ ] First launch city and gyms
- [x] Subscription policy: lift videos for subscribers only, invited testers before payments exist (decided 2026-12-02, section 16)

**One caution on scope.** This is a large product: five features that are each a project of their own, plus security, moderation and store review. If you build it solo with Claude Code, expect months, not weeks, mostly in review, device testing and fixing. If you need a faster first version, ship Phases 0 to 3 (accounts, map, lifts, leaderboards) and add the feed afterward; the leaderboard is what makes the app different.

## 12. Low-cost production setup (overrides sections 2, 6, 7 and 9 where they conflict)

Security does not need paid services: every scanner and hardening step in this plan is free or open source. Truly zero cost is not realistic, though. Plan on the fixed fees below plus one small server, which at launch is likely in the range of $10 to $20 a month (an estimate; confirm each price before committing).

| Item | Choice | Cost notes |
| --- | --- | --- |
| App store accounts | Apple Developer Program and Google Play Console | Required to publish. Apple charges yearly (about $99) and Google charges a one-time fee (about $25); confirm current prices |
| Domain | Any registrar, DNS on Cloudflare | Roughly $10 to $15 a year |
| Server | One small VPS running Docker Compose: Spring Boot API, worker, PostgreSQL with PostGIS, Caddy for automatic HTTPS | Start at 2 GB RAM; move to 4 GB when video scanning goes live. Budget providers charge roughly $5 to $15 a month |
| Database | PostgreSQL in a container on the same server, daily `pg_dump` backups encrypted and copied to a separate R2 bucket | Free. Do not use Supabase's free plan for production: it allows 500 MB, pauses after a week of inactivity, and has no automatic backups |
| Leaderboards | PostgreSQL only at launch, behind a `LeaderboardStore` interface with `SqlLeaderboardStore` (default) and `RedisLeaderboardStore` (later) | The `(gym_id, lift_type, verification_status, weight_kg desc, reps desc)` index (section 17; it was on `e1rm_kg` before) is fast enough for a launch-sized user base. Switch to Redis, which can also run in a container on the same server, when the load test shows the section 6.7 targets slipping |
| Media storage | Cloudflare R2 with two buckets: `quarantine` (private) and `media` (approved files) | Free tier: 10 GB storage, 1 million writes and 10 million reads a month, and no egress fees. Beyond that, about $0.015 per GB-month |
| Map | Mapbox mobile SDK, wrapped in one `MapView` component so it can be swapped for open-source MapLibre | Mapbox mobile maps are billed per monthly active user with a free allowance (about 25,000 users) and need a card on file |
| Edge protection | Cloudflare free plan in front of the API (DDoS protection, TLS, basic rate-limit rules) | Free. Replaces the AWS WAF in section 7 |
| Code scanning | Dependabot, Semgrep Community, gitleaks, Trivy, OWASP ZAP, OWASP Dependency-Check, `npm audit` | Free. CodeQL is free only for public repositories, so skip it if the repo is private |
| Errors and email | Sentry free plan, an email provider with a free tier, Expo push notifications | Free at small scale; the free tiers change, so check them |

**What changes in the earlier sections.**

- Section 2: no AWS and no Terraform. Infrastructure is a `docker-compose.yml` in the repo plus a deploy script.
- Section 6.2: build the SQL-backed leaderboard first. The Redis design stays as the upgrade path.
- Section 7: Cloudflare replaces AWS WAF. Secrets live in GitHub Actions secrets and a root-only `.env` file on the server, never in the repo. Backups go to R2.
- Section 9: two environments, `local` and `prod`. The pipeline builds the image, pushes it to the GitHub container registry, then deploys over SSH with `docker compose pull` and an automatic rollback if the health check fails. Run a throwaway copy of the stack on the same server for ZAP scans.

**Server hardening (free, and required).** Only ports 80 and 443 open to the internet (Cloudflare only); SSH by key only on a non-default port with fail2ban; the database and worker reachable only inside the Docker network; automatic OS security updates; containers run as non-root with read-only filesystems where possible; the media-scanning worker runs with no outbound network access.

**The one security item worth paying for.** An independent penetration test costs real money and prices vary widely. If the budget is zero at launch, ship a limited invite-only beta first, keep public video off, and get the test before opening to the public.

**Keeping video storage free.** A 60-second, muted 720p clip should land around 5 to 10 MB (an estimate to verify), so the 10 GB free tier holds roughly 1,000 to 2,000 videos. Controls: delete rejected videos within 24 hours, cap each user at 100 videos, cap uploads at 5 a day, and show an "R2 storage used" number on the admin page so the first overage is never a surprise.

Pricing sources, as found in search in November 2026: [Cloudflare R2](https://developers.cloudflare.com/r2/pricing), [Supabase](https://supabase.com/pricing), [Mapbox mobile maps](https://docs.mapbox.com/ios/maps/guides/pricing/).

## 13. Secure lift videos (built last, in Phase 7; replaces the video bullets in sections 5.4 and 7)

No software can guarantee that only lifting videos get through, so this design uses layers: limit what can be uploaded, process every file before anyone sees it, check the frames with free models, send anything uncertain to a human, and make reporting easy. Each layer is free to run.

```mermaid
flowchart LR
    subgraph Q["Private quarantine: only the uploader can see it"]
        U["Upload<br/>signed URL, 100 MB<br/>MP4 or MOV, 60 s<br/>real file type checked"] --> P["Processing<br/>re-encode to 720p<br/>no audio or metadata<br/>sample frames"] --> C["Auto checks<br/>explicit score<br/>lifting score<br/>saved with the video"]
    end
    C --> A["Auto-approve<br/>trusted uploader,<br/>confident score,<br/>published right away"]
    C --> H["Human review<br/>new user or unsure,<br/>moderator decides"]
    C --> R["Reject<br/>clearly explicit,<br/>deleted, strike added"]
```

A video moves left to right and only the right-hand outcomes can make it visible to anyone else; the review box is the safety net for everything the models are unsure about.

**13.1 Layer 1: who can upload and what a video is**

- A video can only be attached to a logged lift, never posted on its own. Every video therefore has a gym, a lift, a weight and a number of reps that a reviewer can compare against what the video shows. There is no general video feed.
- Requirements: verified email, age confirmed 18+, at most 5 uploads a day and 100 videos per account, plus whatever the verification policy in section 15.2 requires (an active subscription once it is switched to paid).
- Each video has a visibility setting: public, followers only (default), or only me.

**13.2 Layer 2: safe upload**

- The app asks the API for a pre-signed upload URL for the private `quarantine` bucket. The URL expires in 5 minutes, allows one key, and caps the size at 100 MB.
- The server checks the real file type from its first bytes (not the file name), accepts only MP4 and MOV, and rejects anything over 60 seconds.
- Nothing in `quarantine` is ever served to other users.

**13.3 Layer 3: processing in a sandbox**

A worker container with no outbound network access, a memory limit and a time limit does the following to every upload:

1. Validates the file with `ffprobe` and rejects anything malformed.
2. Re-encodes it with `ffmpeg` to H.264 at 720p, **removing the audio track and all metadata**. This strips hidden data and GPS tags, and removes copyrighted music and spoken abuse in one step. It also shrinks the file, which keeps storage free.
3. Creates a thumbnail and extracts about one frame every two seconds, up to 16 frames.

**13.4 Layer 4: automated checks on the frames**

A small Python service (FastAPI, ONNX Runtime, CPU only) running next to the worker scores the frames with open-source models. Profile pictures will reuse it when they come back (section 16.3). Check the license of each model before using it commercially.

- **Explicit content score** from an open-source NSFW image classifier. This is the safety check.
- **Lifting score** from an open-source image-text model such as CLIP, comparing each frame against prompts like "a person lifting a barbell in a gym" and "something else". This is the "is it a lift" check.
- Scores are saved on the video row. Nothing is sent to a paid service.

**13.5 Layer 5: the decision**

The rule is a pure function with thresholds in config, so it is easy to test and tune:

```java
public enum Decision { AUTO_APPROVE, HUMAN_REVIEW, REJECT }

public Decision decide(ScanScores s, UploaderTrust trust, Thresholds th) {
    if (s.nsfw() >= th.rejectNsfw()) {
        return Decision.REJECT;                       // clearly explicit: never published
    }
    boolean looksLikeLifting = s.liftingScore() >= th.minLifting();
    boolean clean = s.nsfw() <= th.cleanNsfw();
    if (looksLikeLifting && clean && trust.isTrusted()) {
        return Decision.AUTO_APPROVE;                 // confident and a known-good uploader
    }
    return Decision.HUMAN_REVIEW;                     // anything uncertain goes to a person
}
```

- A user is **trusted** after 3 approved videos and no strikes. New users' first videos always go to human review.
- While a video waits for review, only its owner can see it. Approved files are copied to the `media` bucket; rejected files are deleted within 24 hours.
- Rejected videos give the uploader a strike. Three strikes remove the ability to upload, and repeated explicit uploads ban the account.

**13.6 Layer 6: after publishing**

- Report button on every video. Three reports from different users hide the video until a moderator looks; a moderator decision is final. Reports from accounts that have been wrong repeatedly count for less.
- Owners can delete a video at any time, and deleting an account deletes its videos from both buckets.
- Blocked users never see each other's videos.
- The admin page shows the review queue with the lift details beside the video, plus approve, reject and ban buttons. Every action is written to `audit_log`.

**13.7 Data model additions**

| Table | Key columns | Indexes and constraints |
| --- | --- | --- |
| `videos` | id, lift\_id, user\_id, storage\_key, status (uploading, scanning, review, approved, rejected, deleted), visibility, duration\_s, nsfw\_score, lifting\_score, reviewed\_by, reviewed\_at, created\_at | Unique lift\_id (one video per lift); index (status, created\_at) for the queue; index (user\_id, created\_at desc) |
| `user_trust` | user\_id, approved\_videos, strikes, upload\_blocked\_until | Primary key user\_id |

Replace `lifts.video_key` with `lifts.video_id`, which points to `videos`.

**13.8 Honest limits and legal duties**

- The models will make mistakes in both directions: a clip of someone lifting shirtless or posing might be flagged, and an unusual unwanted clip might look enough like a gym to pass. That is why uncertain and new-user videos go to a person and why reporting exists.
- **Launch plan:** for the first month, send every video to human review. Once you have a few hundred reviewed videos, use them to tune the thresholds, then turn on auto-approval for trusted users.
- Hosting user videos carries legal duties, including reporting apparent child sexual abuse material to the National Center for Missing and Exploited Children in the US and responding to copyright takedown notices. Get a lawyer's advice and set up a takedown process and a published contact before public video goes live. The age gate does not stop minors from appearing in gym footage.
- The App Store also requires filtering, reporting, blocking and a published contact for apps with user-generated content; this design covers all four.

**13.9 Tests for this feature**

- Decision function: unit tests for every threshold boundary and each trust state.
- Upload abuse: wrong file type with a video extension, oversized file, 61-second video, truncated file, a file whose name contains path characters, and a reused upload URL. All must be rejected without reaching the worker.
- Isolation: a pending or rejected video's URL returns 404 for everyone except the owner and moderators.
- Sandbox: the worker container cannot make outbound network calls.
- Model quality: build a labeled set of about 200 clips (normal lifting, shirtless lifting, bodybuilding posing, non-gym clips, and explicit test material kept only under legal advice). Set the acceptance bar before tuning: every explicit clip rejected, and most normal lifting clips auto-approved. Re-run it whenever a model or threshold changes.

**13.10 Verified and unverified boards**

This section decides how video connects to the leaderboards.

- **Two boards per gym and lift:** Verified (the lift has an approved video) and Unverified (it does not). Both use the same filters (division, age group, weight class, time range) and are ranked separately. A lift is on exactly one board at a time.
- **Uploading is not verifying.** A lift becomes verified only when its video reaches the approved status, whether automatically or by a moderator. While the video is processing or in review, the lift stays on the Unverified board with a "video in review" tag.
- **Protecting the top of the Verified board.** The automatic checks show that a clip is a real lift, not that the bar weighs what was logged. So any lift that would enter the top 3 of a Verified board, or beat its record, always goes to human review, even for trusted uploaders. The reviewer checks that the plates and reps visible in the video are plausible for the logged weight.
- **Moving between boards:** a rejected or deleted video leaves the lift on the Unverified board. If a moderator finds a verified lift is fake, the lift is removed entirely and the user gets a strike.
- **One person on both boards:** a lifter can appear on both, with different lifts. Each board shows only lifts that belong to it, so the Unverified board shows a lifter's best lift without an approved video.
- **Where each shows up:** the map pin and gym sheet show the Verified record holder with a green check, and fall back to the top unverified lift labeled as unverified if the gym has no verified one. Profiles show both bests, clearly labeled.

**Data and API changes**

- `lifts.verification_status` (unverified, verified), set only by server code from the video's status, never by the client. Index `(gym_id, lift_type, verification_status, weight_kg desc, reps desc)` (section 17 changed it from `e1rm_kg desc`).
- `gym_records` gains `verification_status` in its primary key: `(gym_id, lift_type, user_id, verification_status)`.
- `GET /gyms/{id}/leaderboard` gains `tier=verified|unverified`.
- When Redis is added later, its keys gain a tier segment. Moving a lift between boards means recomputing that lifter's best on the board it left from PostgreSQL, because removing the old score is not enough.

**Tests:** a lift moves to Verified only on approval, stays Unverified on rejection or deletion, returns to Unverified when its video is removed, a lifter with lifts on both boards is ranked correctly on each, a would-be top-3 verified lift is always routed to human review, and a client cannot set `verification_status` directly.

## 14. Following and friends (extends sections 4 and 5.5)

The model is the one Strava uses: following is one-way, and two people who follow each other are friends. Friends need no separate table; it is derived from two follow rows, which keeps the data simple and fast.

**14.1 How it works**

- **Public profile:** tapping Follow takes effect immediately.
- **Private profile (followers only):** tapping Follow sends a request. The button reads "Requested" until the owner accepts or declines.
- **Friends:** if A follows B and B follows A, both profiles show a "Friends" badge, and a Friends filter appears on the feed and the follower lists.
- **Unfollow and remove follower:** anyone can unfollow. The owner of a private profile can also remove an existing follower. Neither action notifies the other person.
- **Block:** removes follows in both directions, cancels pending requests, and hides each person from the other everywhere.
- **Button states in the app:** Follow, Requested, Following, Friends. The relationship comes from one call, `GET /users/{id}/relationship`, so every profile screen needs only one request.

**14.2 Privacy controls**

- Profile visibility: public or followers only. Followers-only hides lifts, videos, posts and the following list from everyone who is not an accepted follower.
- "Appear on gym leaderboards" switch, on by default. Turned off, the user's lifts do not appear on any board, so a private person can still log their own progress.
- Videos have their own visibility (public, followers only, only me), and the stricter of the video and profile settings wins.

**14.3 Data model changes**

| Table | Change |
| --- | --- |
| `follows` | Add `status` (pending, accepted). Primary key (follower\_id, followee\_id). Index (followee\_id, status, created\_at desc) for follower lists and the request inbox |
| `users` | Add `followers_count`, `following_count`, `friends_count`, `show_on_leaderboards`. Counts update through the outbox (section 6.6), and a nightly job recounts them from `follows` to repair drift |
| `blocks` | Unchanged. Every follow, request and list query excludes blocked pairs |

**14.4 Endpoints**

| Method and path | Purpose |
| --- | --- |
| `POST /users/{id}/follow`, `DELETE /users/{id}/follow` | Follow (or request) and unfollow |
| `GET /users/{id}/relationship` | Following, followed by, friends, requested, blocked |
| `GET /users/{id}/followers`, `GET /users/{id}/following`, `GET /users/me/friends` | Cursor-paginated lists, respecting privacy |
| `GET /users/me/follow-requests`, `POST /follow-requests/{id}/accept`, `POST /follow-requests/{id}/decline` | Request inbox |
| `DELETE /users/me/followers/{id}` | Remove a follower |
| `GET /users/search?q=` | Username search using a trigram index; public profiles only, plus people the viewer already follows |
| `GET /users/suggestions` | "Lifters at your gyms" |

**14.5 Finding people**

- **Username search** with a trigram index, so partial names work.
- **Lifters at your gyms:** public-profile users with approved lifts at gyms where the viewer has logged lifts, ordered by how many lifts they have there. This is a single indexed query and needs no uploaded contacts.
- **From the leaderboard:** tapping any name opens their profile with the Follow button.
- Contact-book matching is left out of the MVP, because it means handling other people's phone numbers.

**14.6 Abuse limits (defaults, adjustable in config)**

- 200 follows a day per account and 50 new follow requests a day.
- Declined requests cannot be resent for 30 days.
- Accounts with repeated blocks or reports in a short window are rate limited further and flagged on the admin page.

**14.7 Notifications.** New follower, request received and request accepted, each batched so no one receives more than a few a day, with a per-type off switch.

**14.8 Tests for this feature.** One parameterized test covers every combination of public or private profile, pending, accepted, blocked either way, and friends, and asserts what each viewer can see. Further tests: a private user's posts and videos never appear in a non-follower's feed, counts match `follows` after a burst of follows and unfollows, the daily limits hold, and a block removes the follow in both directions.

## 15. Subscription: Premium unlocks verification (Phase 8)

Everything stays free except one thing: adding lifts to the Verified boards. Premium subscribers can upload a verification video; everyone else logs lifts on the Unverified boards. Viewing is free for all, so anyone can see the Verified boards and the numbers to beat.

**15.1 Free and Premium**

| Feature | Free | Premium |
| --- | --- | --- |
| Account, profile, follows, feed, comments | Yes | Yes |
| Gym map and viewing every board, including Verified | Yes | Yes |
| Logging lifts (they appear on the Unverified board) | Yes | Yes |
| Uploading a verification video, so a lift moves to the Verified board | No | Yes |
| Workout tracker routines (section 19) | 4 | 50 |
| Green check and Verified bests on the profile | Only for lifts verified while subscribed or as an invited tester | Yes |
| Later extras (progress analytics, bracket comparisons, rival alerts) | Basic | Full |

**15.2 The policy switch**

**Replaced by section 16.2:** only `TESTERS_ONLY` (Phase 7) and `PAID_ONLY` (Phase 8) are built; the table and code below are kept for history.

One server-side setting, `verification.policy`, controls who may upload verification videos. It is read on every upload request, so changing it needs no app release.

| Mode | Who can verify | When to use it |
| --- | --- | --- |
| `FREE_BETA` | Everyone | The first weeks after video launches, so the Verified boards fill up |
| `PAID_ONLY` | Active subscribers | Default after the beta |
| `FREE_ALLOWANCE` | Everyone up to N a month; unlimited for subscribers | If paid-only leaves the Verified boards too empty |

```java
public boolean mayUploadVerificationVideo(User user, VerificationPolicy policy, Usage usage) {
    return switch (policy.mode()) {
        case FREE_BETA -> true;
        case PAID_ONLY -> user.hasActiveSubscription();
        case FREE_ALLOWANCE -> user.hasActiveSubscription()
                || usage.verifiedUploadsThisMonth() < policy.monthlyFreeAllowance();
    };
}
```

**15.3 Rules that keep verification trustworthy**

- Paying never skips moderation. Every verified lift follows section 13, including forced human review for any lift that would enter the top 3 of a Verified board.
- A lift verified while subscribed (or as an invited tester) stays verified if the subscription lapses, so the boards stay trustworthy. New uploads stop until the person resubscribes.
- Videos already stored count toward the 100-video cap and stay available after a lapse.
- If a subscription is refunded or revoked by the store, new uploads stop immediately; existing verified lifts are left alone unless a moderator finds them fake.

**15.4 Billing mechanics**

- Digital features unlocked inside an app must be sold through Apple's In-App Purchase and Google Play Billing, not through your own checkout. The stores take a commission on each payment; check current rates and whether Apple's reduced rate for small businesses applies to you.
- Create two auto-renewing subscription products, monthly and yearly, plus an introductory free trial if you want one. Prices live in the store consoles, not in code.
- Write an ADR before Phase 8: use a billing service such as RevenueCat (less code to maintain, but check its current pricing) or integrate the App Store Server API and Google Play Developer API directly (free, but more security-critical code to write and test).
- Show the paywall only when someone taps "Verify this lift", with a clear list of what they get. No ads.

**15.5 Security rules for billing**

- The server decides who is a subscriber, using data verified with Apple or Google. The app can ask for a refresh after a purchase, but it can never tell the server "I am subscribed".
- Store webhooks (App Store Server Notifications and Google Play real-time notifications) are signature-verified, processed idempotently, and every change is written to `audit_log`.
- The upload endpoint checks the policy and the subscription on every request, not just when the screen opens.

**15.6 Data and API additions**

| Table | Key columns | Constraints |
| --- | --- | --- |
| `subscriptions` | user\_id, store (apple, google), product\_id, store\_transaction\_id, status (active, in\_grace, expired, revoked), current\_period\_end, auto\_renew, updated\_at | Unique (store, store\_transaction\_id); index (user\_id, status) |
| `billing_events` | id, store, event\_id, received\_at, processed\_at | Unique (store, event\_id), so a replayed webhook is ignored |

| Method and path | Purpose |
| --- | --- |
| `GET /billing/entitlement` | Current plan, status, and how many verified uploads remain under the active policy |
| `POST /billing/sync` | Ask the server to refresh from the store after a purchase or a restore |
| `POST /billing/webhooks/apple`, `/billing/webhooks/google` | Store notifications (no user token; signature checked) |

**15.7 Launch order**

Ship Phase 7 with `TESTERS_ONLY` (section 16.2), watch how testers use it and how much storage that uses, then ship Phase 8 and switch to `PAID_ONLY`. Choose prices after the tester period, using what you see. A mature app like Strava charges $79.99 a year, but a new niche app will probably need to price lower and test.

**15.8 Tests**

- The policy function for both modes, every subscriber state, and tester and non-tester accounts.
- A client that claims to be subscribed is rejected; an expired, revoked or refunded subscription blocks new uploads.
- A replayed webhook changes nothing; a webhook with a bad signature is rejected.
- A lapse leaves earlier verified lifts verified; resubscribing restores uploads.
- A subscriber's would-be top-3 verified lift still goes to human review.

## 16. What can be uploaded: lift videos for Premium only, no other images for now (decided 2026-12-02; wins over sections 5, 10, 13 and 15 where they conflict)

The owner is the only moderator, so the app limits what can be uploaded at all. That keeps the review work small and makes abuse cost money. Decision record: `docs/adr/0018-upload-rules.md`.

| What | Who can upload |
| --- | --- |
| Lift videos | Premium subscribers (Phase 8); invited testers in Phase 7. The full pipeline in section 13 applies, and paying never skips a check |
| Photo posts | Nobody: removed. Posts are text, plus the record posts generated from lifts |
| Profile pictures | Nobody for now: everyone shows the default picture. Added back after launch, together with the checks in 16.3 |

The app therefore launches in Phase 6 with no uploaded images or videos at all.

**16.1 Photo posts and profile pictures are taken out (start of Phase 6; done 2026-12-02)**

- **Photo posts:** remove the post photo upload purpose, the photo fields on posts, the server's photo processing and the photo picker in the post composer. A new Flyway migration drops the photo columns, and stored post photos are deleted from both buckets.
- **Profile pictures:** a server setting (`liftboard.media.avatars-enabled`, off) makes the avatar endpoints refuse uploads, and the app hides the option and always shows the default picture. The avatar code from Phase 1 stays, because it comes back in 16.3. Stored avatars are deleted, and `avatar_key` is cleared.
- Update `docs/api/openapi.json` and regenerate the app's API types. Only test accounts exist, so no real user loses anything.

**16.2 Lift videos are paid-only**

- The `verification.policy` setting from section 15.2 has two modes instead of three:
  - `TESTERS_ONLY`: only accounts a moderator has marked as video testers (an audited admin action) may upload. Phase 7 ships with this, and every tester video goes to human review.
  - `PAID_ONLY`: active Premium subscribers only. Phase 8 switches to this.
- `FREE_BETA` and `FREE_ALLOWANCE` are dropped.
- Paying never skips moderation: a subscriber's first videos go to human review (section 13.5), and a would-be top-3 verified lift always does (section 13.10).
- **Known child abuse material:** in Phase 7, apply for a free hash-matching service for video frames (for example Microsoft PhotoDNA) and confirm the NCMEC reporting requirements. Until a hash check is in place, no video is auto-approved: every one goes to human review, whatever the uploader's trust. Get legal advice before videos go live (section 13.8).

**16.3 Profile pictures later (after launch, not scheduled)**

When profile pictures come back, each new one is held in quarantine and scanned before anyone else sees it, using the scanning service from Phase 7: hash matching against known abuse images, the nudity classifier, CLIP prompts for gore, weapons and hate symbols, OCR checked by the slur filter, and hashes of rejected pictures. Clear passes publish, clear failures are rejected with a strike, and uncertain ones go to the admin review queue. Until a hash check is in place, every new picture goes to review. Write an ADR when this is scheduled.

**16.4 Tests**

- No endpoint accepts a post photo, and the photo columns are gone.
- With avatars off, the avatar upload is refused, every profile and board row returns no picture, and the setting cannot be changed by a client.
- `TESTERS_ONLY` lets in only marked testers; `PAID_ONLY` only active subscribers; a client cannot mark itself a tester or a subscriber.
- Without a hash check configured, the video decision never returns auto-approve.

## 17. Leaderboards rank by the weight lifted; the big three only (decided 2026-12-03; wins over sections 1, 5.3, 6 and 11 where they conflict)

The user reviewed the redesigned app on a phone and changed how boards work (docs/adr/0020).

- **Ranking:** boards rank by the weight actually lifted. Equal weights go to more reps, then to whoever lifted it first. The estimated one-rep max is still worked out and shown in small type ("est. 336") for sets of more than one rep, but it never decides a rank, a record, a "you were passed" notification or a personal best. The total is the sum of the heaviest squat, bench and deadlift. Progress charts show the heaviest weight per day.
- **Lifts:** squat, bench press and deadlift. Overhead press is removed, and its logs, record posts and notifications are deleted (only test accounts exist).
- **Open division:** the open board includes everyone (men, women and open). Lifters who pick "Open" on their profile compete only there. A weight-class filter on the open board uses the open classes (the men's limits) on every lifter's body weight.
- **"My bracket" filter:** one choice that applies the lifter's own division, age group today and weight class at their latest body weight, and leaves everyone else out.
- **"Beat this" card:** uses exactly the filters of the board on screen, so it can never say "1st" while the board below shows someone ahead. Its targets are a little more weight for a single, or the leader's weight for one more rep.
- **First place:** each board shows its leader on a card in the lift's plate color with a gold medal, the lifter's picture (the default one until pictures return, section 16.3), name and username, and a shimmer that stops when the phone asks for reduced motion.
- **Injury risk (section 11):** a heaviest-weight board pushes people toward heavy sets. Keep the "not training advice" disclaimer, and consider the safety tip for large jumps before launch.

## 18. Levels, XP and achievements (decided 2026-12-06; built in Phase 6)

The user asked for achievements with badges, profile levels and XP, to keep people coming back. The user approved the achievement list below on 2026-12-06 (renaming "Verified Number One" to "Champion"). It is built in Phase 6, before release. Premium achievements switch on with lift videos (Phases 7 and 8). Decision record: `docs/adr/0021-levels-xp-and-achievements.md`.

**18.1 Decisions so far (2026-12-06)**

- No 2x XP booster or daily streak for now. It may come later, if at all. Weekly streaks are only achievements.
- Premium achievements show to free users, locked with a "Premium" tag, and tapping one opens the paywall. They stay hidden from everyone until lift videos exist (Phase 7).
- Built now, before release, as part of Phase 6.
- Achievements and badges get their own page, reached from the profile. Right under the name on the profile, a showcase row shows up to 3 earned badges that the user picks.

**18.2 Levels**

- Everyone starts at level 1 with 0 XP. The highest level is 999.
- XP to go from level n to n + 1 = round(100 + 25 × (n − 1)^1.3). Level 1 to 2 costs 100 XP, level 99 to 100 costs 9,795, and level 998 to 999 costs 197,908.
- Modeled pace for an active lifter (about 4 lifting days a week): level 6 after a week, 17 after 3 months, 30 after a year, 45 after 3 years, about 74 after 10 years. Level 999 needs about 86 million XP: the levels never run out, but nobody will reach the cap.
- The server keeps the 999 thresholds in a table built at startup. `users.total_xp` (bigint) and `users.level` are stored and change in the same transaction as each XP entry, so boards and feeds can show the level without extra queries.

**18.3 Where XP comes from (server only, every amount in config)**

| Action | XP | Limit |
| --- | --- | --- |
| Log a lift | 20 | First 5 lifts of the lifter's local day |
| First lift of the day | +25 | Once a local day |
| New personal best (heaviest weight for that lift, then reps, as in section 17) | +50 | Once per lift type a day |
| Pass someone on a gym's all-time board (the same event as the "you were passed" notification) | +25 | 3 a day |
| Take first place on a gym's board for a lift | +100 | Once per gym and lift every 30 days |
| A lift's video is approved (Premium) | +100 | Every approved lift |
| Unlock an achievement | The achievement's XP | Once per achievement |

- Likes, comments and follows give no XP by themselves, only through achievements, so they cannot be farmed.
- **Taking XP back:** deleting a lift takes back the XP that lift earned. Achievements already earned stay. A moderator removing a lift as fake takes back its XP **and** the achievements that lift unlocked. A level can therefore go down. (A ban already hides the person everywhere and can be undone, so it takes nothing back.)
- "Local day" and "week" use the lifter's time zone: the app sends the phone's IANA zone (checked against the known list) and the server stores it in `users.time_zone`, defaulting to UTC. Weeks run Monday to Sunday.

**18.4 Achievement list (approved 2026-12-06)**

Each achievement has one badge. Tiers set the badge frame: bronze, silver, gold, platinum. Plate counts assume a 20 kg bar with a 20 kg plate per side (60, 100, 140, 180, 220 and 260 kg). In pounds that is 135, 225, 315, 405, 495 and 585 lb, close enough to count for lifters who use pounds.

*Getting started*

| Badge | How to earn it | XP | Tier |
| --- | --- | --- | --- |
| First Rep | Log your first lift | 100 | Bronze |
| The Big Three | Log a squat, a bench press and a deadlift | 150 | Bronze |
| Hello, Gym | Write your first post | 50 | Bronze |
| Training Partner | Follow someone | 50 | Bronze |
| Spotter | Make your first friend (you follow each other) | 100 | Bronze |

*Showing up (lifts logged; a deleted lift no longer counts toward the next tier)*

| Badge | How to earn it | XP | Tier |
| --- | --- | --- | --- |
| Warming Up | 10 lifts | 150 | Bronze |
| Regular | 50 lifts | 300 | Bronze |
| Iron Habit | 100 lifts | 500 | Silver |
| Gym Rat | 250 lifts | 1,000 | Silver |
| Under the Bar | 500 lifts | 2,000 | Gold |
| Thousand Club | 1,000 lifts | 4,000 | Gold |
| Lifer | 2,500 lifts | 8,000 | Platinum |

*Weekly streaks (a week counts when you lift on at least 2 different days)*

| Badge | How to earn it | XP | Tier |
| --- | --- | --- | --- |
| On Track | 4 weeks in a row | 300 | Bronze |
| Locked In | 12 weeks in a row | 1,000 | Silver |
| Half-Year Grind | 26 weeks in a row | 2,500 | Gold |
| Year of Iron | 52 weeks in a row | 6,000 | Platinum |
| Comeback | Log a lift after 30 or more days away | 150 | Bronze |

*Strength: plate clubs (the weight on the bar, any number of reps)*

| Badge | How to earn it | XP | Tier |
| --- | --- | --- | --- |
| Bench: 1 Plate / 2 / 3 / 4 Plates | Bench 60 / 100 / 140 / 180 kg | 100 / 300 / 750 / 1,500 | Bronze / Silver / Gold / Platinum |
| Squat: 1 Plate / 2 / 3 / 4 / 5 Plates | Squat 60 / 100 / 140 / 180 / 220 kg | 100 / 300 / 750 / 1,500 / 2,500 | Bronze / Silver / Gold / Platinum / Platinum |
| Deadlift: 1 Plate / 2 / 3 / 4 / 5 / 6 Plates | Deadlift 60 / 100 / 140 / 180 / 220 / 260 kg | 100 / 300 / 750 / 1,500 / 2,500 / 4,000 | Bronze to Platinum |
| 1,000 lb Club | Total of 454 kg (heaviest squat + bench + deadlift) | 2,000 | Gold |
| 1,200 lb Club | Total of 544 kg | 3,000 | Platinum |
| 1,500 lb Club | Total of 680 kg | 5,000 | Platinum |
| New Best | Your first personal best | 100 | Bronze |
| Always Improving | 10 personal bests | 500 | Silver |
| Relentless | 50 personal bests | 2,000 | Gold |

A plate badge earned with a verified lift shows the green check (section 13.10), so Premium lifters can prove a badge without needing extra achievements. There are no bodyweight-multiple badges (such as "bench your body weight"): together with a shown lift they would give away the lifter's body weight (section 7).

*Gyms and boards*

| Badge | How to earn it | XP | Tier |
| --- | --- | --- | --- |
| Gym Hopper | Lift at 3 different gyms | 200 | Bronze |
| Road Warrior | Lift at 10 different gyms | 1,000 | Silver |
| Overtaker | Pass someone on a gym board | 150 | Bronze |
| Podium | Reach the top 3 of a gym's all-time board for a lift | 300 | Silver |
| Number One | Take first place on a gym's board for a lift | 750 | Gold |
| Triple Crown | Hold first place in squat, bench and deadlift at one gym at the same time | 2,500 | Platinum |
| King of the Hill | Hold a first place for 30 days in a row | 2,000 | Platinum |
| Local Legend | Hold first place at 3 different gyms at the same time | 3,000 | Platinum |

*Social*

| Badge | How to earn it | XP | Tier |
| --- | --- | --- | --- |
| Crew | Have 5 friends | 300 | Silver |
| Following | Have 10 followers | 300 | Silver |
| Crowd Favorite | Get 25 likes on one post | 500 | Gold |

*Premium: verified lifts (locked with a Premium tag for free users; hidden until Phase 7)*

| Badge | How to earn it | XP | Tier |
| --- | --- | --- | --- |
| Caught on Camera | Get your first lift verified | 500 | Silver |
| Verified Big Three | Get a squat, a bench and a deadlift verified | 1,000 | Gold |
| Proof | 10 verified lifts | 1,500 | Gold |
| Verified Best | Get a personal best verified | 300 | Silver |
| Verified Podium | Reach the top 3 of a Verified board | 1,500 | Gold |
| Champion | Take first place on a Verified board | 3,000 | Platinum |

Invited video testers in Phase 7 can earn these too. They are kept if a subscription lapses, the same as verified lifts (section 15.3).

*Secret (hidden on the page until earned)*

| Badge | How to earn it | XP | Tier |
| --- | --- | --- | --- |
| Early Bird | Log a lift before 6 a.m. local time | 100 | Bronze |
| Night Owl | Log a lift after 10 p.m. local time | 100 | Bronze |
| New Year, Same Me | Log a lift on January 1 | 200 | Silver |
| Founding Lifter | Sign up in the first 90 days after launch | 500 | Gold |

**18.5 Profile, achievements page and notifications**

- **Profile header:** the level next to the name. On your own profile, a bar shows the XP to the next level.
- **Showcase:** right under the name, up to 3 earned badges that the user picks and orders. Your own profile shows "Pick badges to show" when none are picked; on someone else's profile the row is hidden when empty.
- **Achievements page:** opened from the profile. It shows the level, XP and "N of M earned", then a section per category. Earned badges are in color with the date earned. Locked ones are grey with progress ("7 of 10"), and Premium ones carry a Premium tag. Tapping a badge opens its details, a "Show on profile" switch and "Share to feed".
- **Other people's pages:** anyone can tap through to someone's achievements page (earned badges only). The page and the showcase follow profile visibility and blocks (section 14.2): a followers-only profile hides them from non-followers, because plate badges reveal lift weights. The level stays visible wherever the name is shown. Level chips on board rows and feed cards come in a second step (ADR 0021).
- **Celebration:** after logging a lift, the app shows any new badges and level-ups in an in-app overlay (it stays still when the phone asks for reduced motion). Achievements that happen later, such as King of the Hill, become an in-app notification and a switchable push within the existing daily cap (ADR 0017). Level-ups never send a push.
- **Share to feed:** only when the user taps it, like record posts (Phase 4 decision). It opens the post composer with the text filled in, so it is an ordinary text post.
- **Badge art:** bundled vector badges in plate colors with a tier frame, nothing uploaded (section 16). Final art waits for the design pass at the end.

**18.6 Data and API (sketch; details go in ADR 0021)**

| Table | Key columns | Constraints |
| --- | --- | --- |
| `xp_events` | id, user\_id, source (lift, first\_of\_day, personal\_best, passed, took\_first, verified, achievement), source\_id, amount, created\_at, reversed\_at | Unique (user\_id, source, source\_id), so a replayed outbox event never pays twice |
| `user_achievements` | user\_id, achievement\_key, earned\_at, lift\_id, verified, seen\_at | Primary key (user\_id, achievement\_key) |
| `achievement_showcase` | user\_id, slot (1 to 3), achievement\_key | Primary key (user\_id, slot); the key must be earned |
| `users` | Add total\_xp, level, time\_zone | level 1 to 999 |

- Achievement definitions live in code (key, category, tier, XP, rule, premium, secret), not in the database. Adding one later runs a backfill that re-checks every user. Re-checking is idempotent.
- A new `progress` feature package listens to outbox events: `lift.changed` (exists), and new ones for board rank changes, follows, posts, likes and video approval. A daily job checks King of the Hill.
- Endpoints: `GET /users/me/progress` (level, XP, unseen unlocks), `GET /users/{username}/achievements`, `PUT /users/me/showcase`, `POST /users/me/achievements/seen`. The client never sends XP or says that it earned something.

**18.7 Tests**

- The level table: thresholds strictly increase, the 999 threshold matches the formula, and no XP total goes past level 999.
- XP: daily limits hold in the lifter's time zone, a replayed event pays once, deleting a lift takes its XP back, and a moderator removal takes back XP and the achievements it unlocked.
- Each achievement rule at its boundary (9 and 10 lifts, 99.9 and 100 kg, a broken streak).
- Premium achievements cannot be earned without an approved video. A client cannot grant XP, mark an achievement, or showcase one it has not earned.
- Privacy: a followers-only profile's showcase and achievements are hidden from non-followers and blocked users, and no response carries body weight.
- The backfill run twice changes nothing.

## 19. Workout tracker (decided 2026-12-07; built in Phase 6)

The owner asked for a private workout routine tracker, with basic pages that are easy to use. Decision record: `docs/adr/0022-private-workout-tracker.md`.

**19.1 Decisions (2026-12-07)**

- **Where it lives:** a **Tracker** button on your own profile, right under the follow counts. It is never shown on someone else's profile. Tapping it opens the tracker, and the bottom bar shows **Routines** and **Calendar** in place of Map and Feed. Going back (the "Profile" button or the Android back button), or tapping Inbox or You, leaves the tracker and the bar shows Map and Feed again.
- **Private:** nothing in the tracker goes to the feed, boards, notifications or XP. No XP for workouts for now, because fake workouts would be easy to farm.
- **Limits:** 4 routines on a free account, 50 with Premium, decided on the server. Nobody has Premium until Phase 8, so the limit is 4 for everyone until then. If Premium ends, extra routines stay usable, but no new one can be made until there are fewer than 4.
- Several workouts can be saved on one day. Weights follow the kg or lb setting.

**19.2 Pages**

- **Routines tab:** each routine with its exercises, "Last done" date, a Start button and an edit button; "N of 4 routines"; New routine (greyed out at the limit, with the reason).
- **Routine editor:** a name, then exercises. Each exercise has one row per set (weight and reps) and "Add set", which copies the last row. "Add exercise" opens the exercise list: search, tap to add, or type a new name and add it, which saves it for every routine. Your own exercises can be deleted from the list unless a routine uses them. An existing routine can be deleted at the bottom; its workouts stay on the calendar.
- **Workout:** opened from Start. The routine's exercises and sets, each set filled in with last time's numbers (from the last workout of that routine, when that set was done), otherwise the routine's numbers. The user changes what is different and taps **Finish and save**. It goes on today's date; arrows move it to an earlier day. 0 reps means the set was skipped.
- **Calendar tab:** the current month (Sunday first) with arrows for other months. Days with a workout are filled in, today is circled, and "2×" shows days with more than one workout. Tapping a filled day opens it.
- **Day:** every workout saved that day with each exercise and set ("60 kg × 8", "Body weight × 12", "Skipped"), and Edit (day and sets) and Delete for each.

**19.3 Data and API**

| Table | Key columns | Notes |
| --- | --- | --- |
| `exercises` | id, user\_id (null for the 27 built-in ones), name | Name unique per list, case ignored; 100 own exercises at most |
| `routines`, `routine_exercises`, `routine_sets` | name; exercise per position; weight\_kg and reps per set | 20 exercises, 10 sets each, 0 to 1000 kg, 1 to 100 reps |
| `workouts`, `workout_exercises`, `workout_sets` | routine\_id, name, performed\_on; exercise id and name; weight\_kg and reps | Names kept when a routine or exercise is deleted; 0 reps is skipped; 10 a day |

Endpoints, all for the signed-in user only: `GET/POST /users/me/exercises`, `DELETE /users/me/exercises/{id}`, `GET/POST /users/me/routines`, `GET/PUT/DELETE /users/me/routines/{id}`, `GET /users/me/routines/{id}/draft`, `GET /users/me/workouts?date=`, `GET /users/me/workouts/calendar?month=`, `POST /users/me/workouts`, `GET/PUT/DELETE /users/me/workouts/{id}`.

**19.4 Tests**

- Rules: name length, 1 to 20 exercises and 1 to 10 sets, weight and rep ranges (0 reps only in a workout), allowed days, the routine limit, and the draft (last time's numbers, skipped sets, an exercise twice, a deleted exercise).
- End to end: the free limit of 4, another user's routines, workouts and exercises answer 404 and cannot be used, names kept after deletes, an exercise in use cannot be deleted, 10 workouts a day, the calendar and day views, the export and account deletion.
- App: the Tracker button only on your own profile, the bar swapping Map and Feed for Routines and Calendar, leaving with the back button, the editor (pounds to kilograms, checks before saving, new exercises), the workout (draft, moving the day, server errors), the calendar and the day view.
