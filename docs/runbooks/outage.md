# Runbook: the app is down or slow

Status: written in Phase 6 before the production server exists. **Not yet exercised.** Correct it
the first time it is used, and after the first deploy.

Work from the top. Each step either finds the cause or rules a layer out. Write down what you see
and when (times in UTC): the notes become the incident summary at the end.

## 1. Confirm it, and how wide it is

From your own phone and computer (not the server):

```bash
curl -sS -o /dev/null -w "%{http_code} %{time_total}s\n" https://API_HOST/api/v1/health
```

| Answer | Means | Go to |
| --- | --- | --- |
| `200` in under a second | The API and database are up. Problem is narrower (one feature, one phone, the app build) | Step 5 |
| `200` but slow (seconds) | Overloaded server or slow database | Step 4 |
| `502`, `503` or `504` from Caddy | Caddy is up, the API is not answering | Step 3 |
| A Cloudflare error page (5xx with a Cloudflare ray id) | Cloudflare cannot reach the server | Step 2 |
| Times out, DNS error | DNS, Cloudflare, or the whole server | Step 2 |

Check https://www.cloudflarestatus.com too; if Cloudflare itself is down there is nothing to fix on
our side but waiting.

## 2. Is the server alive?

```bash
ssh -p SSH_PORT deploy@SERVER_IP          # straight to the server, not through Cloudflare
uptime; df -h /; free -m
```

- Cannot connect: open the provider's web console. Reboot from there if the server hangs. If the
  provider reports an outage, wait and post a status note (step 7).
- Disk at or near 100%: step 6.
- Server fine: `cd /opt/liftboard && docker compose -f docker-compose.prod.yml ps`. Every service
  should be `running (healthy)`.

## 3. Which container is unhappy?

```bash
cd /opt/liftboard
docker compose -f docker-compose.prod.yml ps
docker compose -f docker-compose.prod.yml logs --no-color --tail 200 api
docker compose -f docker-compose.prod.yml logs --no-color --tail 100 db
```

Logs are JSON, one line per event; search them by `requestId` or `level`:
`... logs api | grep '"log.level":"ERROR"' | tail -20`.

| You see | Do |
| --- | --- |
| `api` restarting, "required" or "refuses to start" in the log | A setting in `.env` is missing or wrong. Fix it, then `docker compose -f docker-compose.prod.yml up -d` |
| `api` restarting with `OutOfMemoryError` or exit code 137 | It hit its memory limit. Restart it (`... restart api`) to recover, then look at what used memory (step 4) |
| A Flyway or migration error | A migration failed at startup. Roll back to the last good image (`deploy.md`, "Roll back by hand"). Never edit the schema by hand |
| `db` not healthy | `... logs db`. Usually a full disk (step 6) or memory. `... restart db`, then `... restart api worker` |
| Everything healthy but Caddy answers 502 | `... logs --tail 100 caddy`. Restart Caddy: `... restart caddy` |
| Problems began right after a deploy | Roll back to the previous image first, investigate after (`deploy.md`) |

## 4. Slow, not down

```bash
docker stats --no-stream
docker compose -f docker-compose.prod.yml exec db \
  psql -U liftboard -d liftboard -c "SELECT state, count(*) FROM pg_stat_activity GROUP BY state;"
docker compose -f docker-compose.prod.yml exec db \
  psql -U liftboard -d liftboard -c "SELECT now() - query_start AS running, left(query, 120) FROM pg_stat_activity WHERE state = 'active' ORDER BY running DESC LIMIT 5;"
```

- One query running for minutes: note it, then cancel it with
  `SELECT pg_cancel_backend(<pid>);`. Open an issue with the query: it needs an index or a rewrite.
- Many connections waiting: the API's connection pool is saturated, usually behind one slow query.
- CPU pinned by traffic you do not recognize: in Cloudflare, Security > Events shows who. Turn on
  "Under Attack" mode or add a rate-limit rule for the path; per-IP limits in the API still apply.

## 5. Narrower problems

- **One feature fails:** find a failing request's `requestId` (every error response carries it in its
  body and in the `X-Request-Id` header) and search the API log for it.
- **Only one phone, or only after an app update:** probably the app, not the server. Check that the
  version calls the right API host, and that old app versions still work against the API (the
  contract check in CI should have caught a break).
- **Emails stop arriving:** check the email provider's dashboard for a suspended account or a used-up
  free allowance. Sign-up and password reset depend on email.
- **Pushes stop:** check https://status.expo.dev. Notifications still appear inside the app.
- **Map is blank:** map tiles come straight from OpenFreeMap to the phone (ADR 0008). Check that it
  answers; if it is gone, switch `EXPO_PUBLIC_MAP_STYLE_URL` in a new app build.

## 6. Full disk

```bash
df -h /
docker system df
sudo du -xh /var/lib/docker --max-depth 2 | sort -h | tail
```

- Old images: `docker image prune --force --filter "until=168h"` (the deploy script does this too).
- Container logs are capped by the logging settings in `docker-compose.prod.yml`; if one is huge,
  that cap is missing.
- The database volume growing is real data: move to a bigger disk or plan (the provider's panel).
  Do not delete database files.

## 7. Tell people, and close it

- While it is down for more than a few minutes, post a short note where users will look (the store
  listing's support page or the help site): what is broken, that you are on it, no guesses about
  times.
- When it is fixed, confirm with step 1 from outside, then watch the logs and error rate for 15
  minutes.
- Within two days, write an incident summary in `docs/incidents/YYYY-MM-DD-short-name.md`: what users
  saw, timeline, cause, fix, and what will stop it happening again. Blame no one. Turn each "stop it
  happening again" into an issue.
