# Integration tests

Tests here start the whole application against a real PostgreSQL with PostGIS and call it over
HTTP. They are tagged `integration` and run with `./gradlew integrationTest` (or `check`), not
with `./gradlew test`. See `docs/adr/0005-test-tiers.md`.

| File | Role |
| --- | --- |
| `IntegrationTest` | Base class: random port, `test` profile, HTTP helpers. Extend it |
| `TestDatabase` | Starts the PostGIS container once per run, or uses `LIFTBOARD_TEST_DB_URL` |
| `ApplicationIT` | The app starts, migrates, answers; nothing is reachable without a token |
| `OpenApiContractIT` | The running API equals `docs/api/openapi.json` |
| `WorkerModeIT` | The `worker` profile starts with no web server and no migrations |
| `TestBeans` | The only test doubles: an email recorder and Apple/Google tokens signed with a test key; plus a SQL statement counter wrapped around the real DataSource |
| `AuthFlowIT` | Signup, login, refresh, logout and password reset, including enumeration, brute-force and token-theft cases |
| `SocialSignInIT` | Sign in with Apple and Google: profile step, nonce, audience and issuer checks, no account linking |
| `AccessTokenIT` | Only unexpired tokens we signed, for our audience, open protected endpoints |
| `AvatarIT` | Profile pictures with the switch on (they are off everywhere for now) |
| `UserAccountIT` | Profiles, privacy, profile pictures refused while switched off, export, deletion, purge; user B cannot touch user A's data |
| `GymIT` | The import, the map, search, nearby, suggestions and reports |
| `LiftIT` | Logging (every check, daily limit, location flag), deletion (user B gets 404), history privacy, export and account deletion |
| `LeaderboardIT` | Boards, filters, hidden lifters, totals, pages, both tiers, "Beat this", records and stats over HTTP |
| `LeaderboardCorrectnessIT` | The SQL store against `ReferenceLeaderboard` (a naive Java ranking) on random data, every board, many filters, every page |
| `LeaderboardSeedCheckIT` | The same on the 1,000,000-lift seed; tagged `seed`, run only by `./gradlew seedCheck` |
| `OutboxIT` | Events run after commit, need a transaction, retry with back-off and are given up after 10 tries |
| `SocialIT` | Follows, requests, declines (30-day rule), friends, daily limits, counts after a burst, people lists and search |
| `BlockIT` | Phase 4's "done when": a blocked user is a 404 on every endpoint, both ways; boards keep the row without a profile link |
| `FeedIT` | Record and text posts (photo posts are gone), the three tabs, paging, likes, comments, privacy, suggestions, deletion and export; the feed's SQL agrees with `Audience` |
| `QueryCountIT` | The N+1 guard: every list runs the same few SQL statements for one row as for a full page |
| `FeedSeedCheckIT` | Feed pages match a reference query on the social seed and stay fast; tagged `seed`, run only by `./gradlew seedCheck` |
| `SocialTestSupport` | API helpers shared by the Phase 4 tests |
| `ModerationTestSupport` | Phase 5 helpers: make a staff account and sign in with a real TOTP code, admin calls, reports, audit counts |
| `StaffAccessIT` | Staff sign-in with password and code, one answer for every failure, codes used once, staff and app tokens never mix, roles taken away at once |
| `BanIT` | Phase 5's "done when", part two: a ban ends every session at once and hides everything; unbanning restores it |
| `ModerationIT` | Reports, hiding after 3 reporters, every moderator action (and part one of "done when": each is in the audit log), the text filter |
| `NotificationIT` | Notifications for likes, comments, follows and passes; switches, devices, grouped pushes and the 5-a-day cap |
| `Fixtures` | Gyms, lifters, lifts, follows, blocks and posts written straight to the database, for control the API does not give |

Tests share one application context. Keep data unique (`newEmail()`, `newUsername()`, and a random client IP
per test instance) instead of cleaning tables; the audit log cannot be cleaned anyway.

There are no database mocks here, by rule.
