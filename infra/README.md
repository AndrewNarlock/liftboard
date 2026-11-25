# infra

Everything needed to run LiftBoard in containers. There is no cloud console to click through and
no Terraform: these files are the whole infrastructure (docs/PLAN.md section 12).

| File | What it is |
| --- | --- |
| `docker-compose.local.yml` | Local development: PostGIS and the API. Redis is optional (`--profile redis`) |
| `docker-compose.prod.yml` | Production on one server: Caddy, API, worker, PostGIS |
| `Caddyfile` | HTTPS and reverse proxy; hides operational endpoints from the internet |
| `deploy.sh` | Runs on the server: start a new version, verify it, roll back if unhealthy |
| `local-postgres-setup.sql` | Local development without Docker: creates the databases in a directly installed PostgreSQL (see `backend/README.md`) |

## Local

From the repo root:

```bash
docker compose up --build        # start; API on http://localhost:8080
docker compose down              # stop, keep data
docker compose down --volumes    # stop and wipe the database
```

No `.env` is needed. Ports are bound to 127.0.0.1. To reach the API from a real phone on your
Wi-Fi, put `LIFTBOARD_API_BIND=0.0.0.0` in a `.env` file at the repo root.

## Production

Never started by hand; see [docs/runbooks/deploy.md](../docs/runbooks/deploy.md) and
[ADR 0004](../docs/adr/0004-single-server-deployment.md).

## Things to know

- The PostGIS image tag appears in three places that must agree: both Compose files and
  `TestDatabase.IMAGE` in the backend tests.
- `postgis/postgis` is published for x86-64 only. Pick an x86-64 server; on an Apple Silicon Mac
  Docker runs it under emulation, which is slower but works.
- These files were written on a machine without Docker and have not been started yet. The first
  real run is the nightly ZAP job in CI (`security.yml`), which brings up the local stack.
