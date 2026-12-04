# Runbook: a secret has leaked

Status: written in Phase 6 before the production server exists. **Not yet exercised.** Correct it
the first time it is used.

A secret has leaked if it was committed to git (even on a branch, even if deleted later), pasted in
a chat, issue, screenshot or log, left on a lost laptop, or seen by someone who should not have it.
**Assume it is being used.** Rotate first, investigate after.

## 1. Rotate it now

Rotating means: make a new value, put it where it is used, restart what uses it, then **revoke the
old value** at its source. Deleting the file or the commit is not enough; git history, forks, caches
and CI logs keep copies.

Server values live in `/opt/liftboard/.env` (owner-only, `chmod 600`). After changing `.env`:

```bash
cd /opt/liftboard
docker compose -f docker-compose.prod.yml up -d     # recreates the containers that use the value
docker compose -f docker-compose.prod.yml ps        # all healthy?
```

| Secret | Where it lives | Rotate | Side effects |
| --- | --- | --- | --- |
| `LIFTBOARD_TOKEN_SIGNING_KEY` | server `.env` | `openssl rand -base64 32`; also change `LIFTBOARD_TOKEN_SIGNING_KEY_ID` (for example `k1` to `k2`) | Every access token stops working. The app renews its token with the refresh token, so users barely notice. Staff tokens have no refresh, so moderators sign in again. Anyone holding the leaked key could forge any user's token until now: also do step 2 |
| `LIFTBOARD_HMAC_KEY` | server `.env` | `openssl rand -base64 32` | Codes already emailed stop working (people ask for a new one). Staff TOTP secrets are encrypted under a key derived from it, so **every staff member must be granted again** (moderation runbook) and add the new secret to their authenticator. Audit-log IP hashes before and after no longer match each other |
| `LIFTBOARD_DB_PASSWORD` | server `.env` | `docker compose ... exec db psql -U liftboard -d liftboard -c "ALTER USER liftboard PASSWORD 'NEW';"`, then update `.env` and `up -d` | Brief API restart. The database has no public port, so a leak matters only together with server access: check step 3 |
| `LIFTBOARD_SMTP_PASSWORD` (and username) | server `.env`; email provider | Create a new SMTP credential in the provider's dashboard, update `.env`, `up -d`, delete the old one | Someone could send email as us: check the provider's sending log |
| `LIFTBOARD_R2_ACCESS_KEY_ID` / `..._SECRET_ACCESS_KEY` | server `.env`; Cloudflare | Cloudflare > R2 > Manage API tokens: create a new token limited to the two buckets, update `.env`, `up -d`, delete the old token | Someone could read or delete stored files: check the buckets |
| `LIFTBOARD_EXPO_ACCESS_TOKEN` | server `.env`; expo.dev | expo.dev > Account settings > Access tokens: create, update `.env`, `up -d`, revoke the old one | Someone could send pushes to our users' phones |
| `DEPLOY_SSH_KEY` | GitHub Actions secret; server `~deploy/.ssh/authorized_keys` | `ssh-keygen -t ed25519 -f deploy_key -N ""`; replace the public key on the server and the private key in GitHub; delete the local copies | Someone could deploy or run commands as the deploy user: also do step 3 |
| The server's `ghcr.io` read token | server `~/.docker/config.json` | GitHub > Settings > Developer settings: create a read-packages token, `docker login ghcr.io` again, delete the old token | Someone could pull our image (code, no secrets) |
| `NVD_API_KEY`, `EXPO_TOKEN` | GitHub Actions secrets | Request a new key, replace the secret, revoke the old | Low impact |
| Firebase key in `mobile/google-services.json` | never in git (`.gitignore`); built into the Android app | Google Cloud console > APIs > Credentials: check the key is restricted to the app's package and the FCM API; rotate if it is not | This key ships inside every Android app, so it is not truly secret; the restrictions are what protect it |
| Apple and Google sign-in, store accounts | the providers' consoles | Change the account password, check second factors and the account's members | Someone could publish an app update: check the store consoles for unexpected builds |
| Personal passwords (GitHub, Cloudflare, provider, registrar) | you | Change the password, sign out all sessions, check that 2FA is on and the recovery details are yours | These accounts control everything above |

## 2. If someone could have impersonated users

A leaked token-signing key, or a leaked database dump with refresh-token hashes, means sessions
cannot be trusted. After rotating, end every session so everyone signs in again:

```bash
docker compose -f docker-compose.prod.yml exec db psql -U liftboard -d liftboard -c \
  "UPDATE refresh_tokens SET revoked_at = now(), revoke_reason = 'LOGOUT_ALL' WHERE revoked_at IS NULL;"
```

Access tokens last 15 minutes, so within that time every app is signed out.

## 3. Find out whether it was used

- **Server access** (SSH key, server password): `last`, `sudo journalctl -u ssh --since "-7 days"`,
  `cat ~deploy/.ssh/authorized_keys` (only the keys you expect?), `docker ps -a` (only our
  containers?), `sudo crontab -l` and `crontab -l` for each user. If anything is unexplained, treat
  the server as compromised: build a new server from the runbooks, restore the database from a
  backup taken before the intrusion, and rotate every secret in the table.
- **Audit log** (admin page > Audit log): staff sign-ins, bans, removals you did not do.
- **Provider dashboards**: unusual email sending, R2 requests, Expo push volume, Cloudflare logins.
- **GitHub**: Settings > Security log; Actions runs you did not start.

## 4. If it was committed to git

Rotation (step 1) is the fix. Rewriting history only reduces the copies lying around:

1. Rotate first. A rewritten history does not un-leak anything.
2. If the repository is private and the value is rotated, leave the history alone unless it holds
   personal data. If it is public, or holds personal data, remove the file from history with
   `git filter-repo`, force-push, and ask GitHub support to clear cached views.
3. Never add a real secret to `.gitleaksignore`. That file is only for false positives such as test
   vectors.

## 5. Afterwards

- Write an incident summary in `docs/incidents/YYYY-MM-DD-short-name.md`: what leaked, how, for how
  long, whether it was used, what was rotated, and what stops it happening again.
- If personal data may have been exposed, the privacy policy and the law may require telling the
  people affected and a data protection authority within a deadline (72 hours in the EU and UK).
  Decide this the same day; take advice if unsure.
