# ADR 0004: One image, one server, migrate on start, deploy by digest with rollback

- Status: accepted
- Date: 2026-11-11

## Context

`docs/PLAN.md` section 12 fixes the hosting: one small server (2 GB RAM to start) running Docker
Compose with Caddy, the API, a background worker and PostgreSQL, deployed over SSH from GitHub
Actions "with an automatic rollback if the health check fails", with "Flyway migrations run before
the new version starts". Phase 0 has to turn that into files without a server to test on yet.

## Decision

- **One image for API and worker.** The worker is the same application started with the extra
  Spring profile `worker`: no web server, no migrations. One build, one scan, one version.
- **The API applies migrations when it starts**, before it accepts traffic. With a single API
  container this is "before the new version starts"; no separate migration job is needed. The
  worker waits for the API to be healthy.
- **Migrations must be backward compatible** (add first, remove in a later release), so the
  previous image keeps working after a rollback.
- **Deploy by image digest.** `deploy.yml` builds, scans and pushes the image, then passes
  `ghcr.io/...@sha256:...` to `infra/deploy.sh`, so the server runs exactly the scanned bytes.
- **Rollback is automatic.** `deploy.sh` waits for healthy containers and a working
  `/api/v1/health`; on failure it restarts the previous image, recorded in `.deployed-image`.
- **Two health endpoints.** `/actuator/health/*` is for Docker and Caddy's health check and is
  served only on the internal management port 8081, which is never published or proxied (Caddy
  also refuses `/actuator` paths, as a second guard). `/api/v1/health` is the public, documented
  endpoint the app and the deploy script call.
- **Containers are locked down:** non-root user, read-only filesystem, all Linux capabilities
  dropped, memory limits, and a database network with no route to the internet.

## Alternatives considered

- A separate one-shot migration container: cleaner in theory, more moving parts on one server.
- Separate worker codebase or image: nothing justifies it before the outbox exists (Phase 3).
- Blue-green with two API containers: needs double the memory on a 2 GB server.
- Kubernetes or a managed platform: against the plan's cost and simplicity goals.

## Consequences

- A deploy restarts the API, so there are a few seconds without service. Acceptable at launch;
  revisit when it is not.
- The idle worker uses memory (capped at 384 MB) until Phase 3 gives it work.
- A migration that is not backward compatible makes rollback unsafe. Review migrations for this.
- **Not yet exercised.** The Compose files, `deploy.sh` and `deploy.yml` were written without
  Docker or a server available. `deploy.sh` passes a syntax check only. Expect fixes the first
  time they run; the real production setup, backups and server hardening are Phase 6.
