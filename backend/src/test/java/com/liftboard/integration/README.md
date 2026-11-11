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

There are no database mocks here, by rule.
