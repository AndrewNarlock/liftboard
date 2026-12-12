# Architecture decision records

One short file per significant technical decision: what was decided, why, and what it costs.
To add one, copy `0000-template.md`, take the next number, and add it to this list.

| ADR | Decision |
| --- | --- |
| [0001](0001-spring-boot-4-on-java-21.md) | Spring Boot 4.1 on Java 21, because Spring Boot 3 no longer gets free security patches |
| [0002](0002-api-error-format.md) | One error format for the whole API (RFC 9457 problem details) |
| [0003](0003-api-contract-and-typed-client.md) | Committed OpenAPI contract and a generated TypeScript client |
| [0004](0004-single-server-deployment.md) | One image, one server, migrate on start, deploy by digest with rollback |
| [0005](0005-test-tiers.md) | Two backend test tiers, split by whether they need a database |
| [0006](0006-in-house-authentication.md) | In-house authentication: short JWTs, rotating refresh tokens, emailed codes |
| [0007](0007-media-storage-and-avatars.md) | Media behind one storage interface (R2 or local disk); avatars re-encoded on the server |
| [0008](0008-maplibre-and-openstreetmap.md) | MapLibre with free OpenFreeMap tiles instead of Mapbox; gyms imported from OpenStreetMap |
| [0009](0009-in-memory-map-cache.md) | Map answers cached in the API's memory (Caffeine) instead of Redis |
| [0010](0010-sql-leaderboards-from-lifts.md) | Leaderboards ranked in SQL straight from the lifts table, behind a `LeaderboardStore` |
| [0011](0011-transactional-outbox.md) | Transactional outbox, run right after commit and swept by the worker |
| [0012](0012-follows-and-blocks-in-users.md) | Follows and blocks live in the users feature; blocked lifters stay on boards without a profile link |
| [0013](0013-feed-built-on-read.md) | The feed is built when read, one query per page, with per-author index probes |
| [0014](0014-post-audience.md) | Each post is for everyone (on Nearby, pinned to a gym) or for followers only |
| [0015](0015-reports-moderation-and-text-filter.md) | Reports, hiding instead of deleting, reversible bans, fake lifts deleted, and a slur and spam filter |
| [0016](0016-staff-access-and-immediate-revocation.md) | Staff sign in to a separate admin page with a TOTP code; every token is checked so a ban is immediate |
| [0017](0017-notifications-and-push-batching.md) | Notifications as rows; pushes through Expo, batched and capped at five a day |
| [0018](0018-upload-rules.md) | Lift videos for Premium only; no photo posts; profile pictures off until after launch |
| [0019](0019-tabs-theme-and-image-icons.md) | Bottom tabs from expo-router, a saved light or dark theme, icons as tinted images, a map style per theme |
| [0020](0020-rank-by-weight-big-three-open-is-everyone.md) | Boards rank by the weight lifted, then reps; only squat, bench and deadlift; the open board is everyone; "my bracket"; the card follows the board's filters |
| [0021](0021-levels-xp-and-achievements.md) | Levels to 999, an XP ledger, achievements defined in code and a 3-badge showcase, in a `progress` feature |
| [0022](0022-private-workout-tracker.md) | A private workout tracker (routines, saved exercises, a calendar) in a `training` feature, opened from the profile; 4 routines free, 50 with Premium |

Decisions the plan asks for later: billing integration (before Phase 8).
