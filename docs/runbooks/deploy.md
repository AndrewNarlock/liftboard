# Runbook: deploy and roll back

Status: written in Phase 0 before any server existed. **None of this has been run yet.** Phase 6
sets up the real server and must correct this file as it goes.

## How a deploy works

1. In GitHub: Actions > Deploy > Run workflow, on `main`.
2. The workflow builds the backend image, scans it, and pushes it to the GitHub container registry.
3. After approval of the `production` environment, it copies `docker-compose.prod.yml`,
   `Caddyfile` and `deploy.sh` to `/opt/liftboard/` on the server and runs
   `deploy.sh <image@digest>`.
4. `deploy.sh` pulls the image and starts it. The API applies database migrations as it starts.
5. If every container is healthy and `/api/v1/health` answers, the image reference is saved in
   `/opt/liftboard/.deployed-image`. Otherwise the previous image is started again and the
   workflow fails.

## One-time setup

GitHub, under Settings > Secrets and variables > Actions:

| Secret | Value |
| --- | --- |
| `DEPLOY_HOST` | Server address |
| `DEPLOY_PORT` | SSH port (not 22, per the plan) |
| `DEPLOY_USER` | A user that may run Docker, not root |
| `DEPLOY_SSH_KEY` | Private key for that user, used for deploys only |
| `DEPLOY_KNOWN_HOSTS` | Output of `ssh-keyscan -p <port> <host>`, checked against the server |

Under Settings > Environments, create `production` and add yourself as a required reviewer.

On the server:

- Docker Engine with the Compose plugin.
- `/opt/liftboard/` owned by the deploy user.
- `/opt/liftboard/.env` with the values marked REQUIRED in `.env.example`, `chmod 600`. Since
  Phase 1 that includes the two secret keys (`openssl rand -base64 32` each), an SMTP account from
  an email provider's free tier, and an R2 API token limited to the two buckets. The API refuses
  to start if any is missing, so the deploy's health check fails and it rolls back.
- Two private R2 buckets (`liftboard-quarantine`, `liftboard-media`). Add a lifecycle rule that
  deletes objects in the quarantine bucket after 1 day, as a backstop to the clean-up job.
- `docker login ghcr.io` with a token that can only read packages (the repository is private).
- DNS for the API host name pointing at the server through Cloudflare, SSL mode "Full (strict)".
- `LIFTBOARD_SUPPORT_EMAIL` in `.env`: a mailbox someone reads. The ban email and the "suspended"
  message tell people to write there; the API refuses to start without a real address.
- `LIFTBOARD_ADMIN_ALLOWED_IPS` in `.env`: the addresses that may open `/admin` and its API
  (space-separated, CIDR allowed). Unset, Caddy answers 404 to everyone. When a moderator's home
  address changes, edit the line and run `docker compose -f docker-compose.prod.yml up -d caddy`.
  Cloudflare Access (free for small teams) is a later alternative that does not depend on fixed
  addresses.

Server hardening (firewall limited to Cloudflare, SSH keys only, fail2ban, automatic updates) and
database backups are Phase 6 work, listed in `docs/PLAN.md` section 12.

## Cloudflare's address ranges

The `Caddyfile` trusts `CF-Connecting-IP` only from Cloudflare's published ranges, so per-IP rate
limits and the admin allow-list see the real client. Cloudflare rarely changes these ranges. Every
few months, compare https://www.cloudflare.com/ips-v4 and /ips-v6 with the `trusted_proxies` line
and update it if they differ. A missing range makes visitors through it share one rate-limit bucket
(the edge server's address); it never lets anyone pretend to be another address.

## Roll back by hand

`deploy.sh` rolls back by itself when a new version is unhealthy. To go back to an older version
that was healthy when deployed:

```bash
cd /opt/liftboard
./deploy.sh ghcr.io/<owner>/liftboard-api@sha256:<digest of the older image>
```

Image digests are in the log of each Deploy workflow run. This is only safe because migrations are
kept backward compatible: the older code must still work with the newer schema.

## If a deploy fails

- "deploy failed; rolled back": the site is on the previous version. Read the API log lines the
  script printed, fix the cause, deploy again.
- "deploy failed AND rollback failed": the site may be down. On the server:
  `docker compose -f docker-compose.prod.yml ps` and `... logs --tail 200 api db`. The usual
  causes are a missing value in `.env`, a full disk (`df -h`), or a database that did not start.
- Never edit the database or containers by hand to "fix" production. Fix the code or the
  configuration and deploy.
