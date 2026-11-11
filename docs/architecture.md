# Architecture

How LiftBoard is put together as of Phase 0. The target design is in [PLAN.md](PLAN.md); the
reasons behind individual choices are in [adr/](adr/). Update this file whenever a phase changes
the picture.

## What exists today

Phase 0 is the foundation: both projects build, test and talk to each other, but there are no
product features yet. The only endpoint is the health check.

```mermaid
flowchart LR
    Mobile["Mobile app<br/>Expo, React Native"] -->|"HTTPS, JSON"| Caddy
    subgraph Server["One server, Docker Compose"]
        Caddy["Caddy<br/>HTTPS, blocks /actuator"] --> API["Spring Boot API"]
        Worker["Worker<br/>same image, profile 'worker'<br/>idle until Phase 3"]
        API --> PG[("PostgreSQL 16<br/>+ PostGIS")]
        Worker --> PG
    end
```

Cloudflare (in front of Caddy), Cloudflare R2 (media) and Redis (optional) arrive in later phases.

## Repository layout

```
backend/   Spring Boot API and worker (Java 21, Gradle), organized by feature
mobile/    Expo app (TypeScript, Expo Router, TanStack Query)
infra/     Docker Compose files, Caddy config and the deploy script
tools/     api-client/ generates the app's API types; import and load tools come later
docs/      PLAN.md, this file, api/openapi.json (the API contract), adr/, runbooks/
.github/   CI workflows and Dependabot
```

## Backend

Packages under `com.liftboard` are features, plus two shared ones:

| Package | Role |
| --- | --- |
| `common` | Error format, request ids. Depends on no feature |
| `config` | Security rules, CORS, clock, OpenAPI description, settings |
| `system` | The public health endpoint |
| `auth`, `users`, `media`, `gyms`, `lifts`, `leaderboard`, `feed`, `moderation`, `notifications` | Empty until their phase |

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
the PostGIS and pg_trgm extensions. Tables arrive with their features.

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
src/lib/              configuration, query client
src/theme/            colors, spacing, light and dark
```

Server data goes through TanStack Query. Every failed call becomes an `ApiFailure` (`network`,
`timeout` or `api`), so screens handle errors one way. The backend URL comes from
`EXPO_PUBLIC_API_URL`; a release build refuses anything that is not HTTPS.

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
