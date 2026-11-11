# resources

| File | Loaded when |
| --- | --- |
| `application.yml` | Always. Shared settings; connection details come from environment variables |
| `application-local.yml` | Profile `local`: defaults for the local Docker database, API docs on |
| `application-prod.yml` | Profile `prod`: JSON logs, no defaults for anything secret |
| `application-worker.yml` | Profile `worker`, added to `local` or `prod`: no web server, no migrations |
| `db/migration/` | Flyway SQL, applied in version order when the API starts |

Rules: no secrets in these files, and a merged migration is never edited; add a new one.
