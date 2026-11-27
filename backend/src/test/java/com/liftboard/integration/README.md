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
| `TestBeans` | The only test doubles: an email recorder and Apple/Google tokens signed with a test key |
| `AuthFlowIT` | Signup, login, refresh, logout and password reset, including enumeration, brute-force and token-theft cases |
| `SocialSignInIT` | Sign in with Apple and Google: profile step, nonce, audience and issuer checks, no account linking |
| `AccessTokenIT` | Only unexpired tokens we signed, for our audience, open protected endpoints |
| `UserAccountIT` | Profiles, privacy, avatars (end to end), export, deletion, purge; user B cannot touch user A's data |
| `GymIT` | The import, the map, search, nearby, suggestions and reports |
| `LiftIT` | Logging (every check, daily limit, location flag), deletion (user B gets 404), history privacy, export and account deletion |
| `LeaderboardIT` | Boards, filters, hidden lifters, totals, pages, both tiers, "Beat this", records and stats over HTTP |
| `LeaderboardCorrectnessIT` | The SQL store against `ReferenceLeaderboard` (a naive Java ranking) on random data, every board, many filters, every page |
| `LeaderboardSeedCheckIT` | The same on the 1,000,000-lift seed; tagged `seed`, run only by `./gradlew seedCheck` |
| `OutboxIT` | Events run after commit, need a transaction, retry with back-off and are given up after 10 tries |
| `Fixtures` | Gyms, lifters and lifts written straight to the database, for control the API does not give |

Tests share one application context. Keep data unique (`newEmail()`, `newUsername()`, and a random client IP
per test instance) instead of cleaning tables; the audit log cannot be cleaned anyway.

There are no database mocks here, by rule.
