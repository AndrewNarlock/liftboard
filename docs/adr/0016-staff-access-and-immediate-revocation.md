# ADR 0016: Staff access with a TOTP second factor, a separate admin page, and immediate revocation

- Status: accepted
- Date: 2026-11-30

## Context

Section 7 of the plan says moderator and admin roles are separate from normal users, need a second
factor, and are limited to the admin web page. Phase 5's definition of done says a banned user's
sessions are revoked immediately. Access tokens are stateless 15-minute JWTs (ADR 0006), so revoking
refresh tokens alone would leave a banned account working for up to 15 minutes. Everything must stay
free (no paid identity provider, no SMS).

## Decision

**Who is staff** is a `staff_members` row (role `MODERATOR` or `ADMIN`) on a normal account. Rows are
added and removed only from the server's command line (the `staff` profile, see
docs/runbooks/moderation.md), never through the API, so no endpoint bug can promote anyone. Every
grant and revoke is audited.

**Second factor: TOTP** (RFC 6238, 6 digits, 30 s, SHA-1, one step of drift either way), the codes
every authenticator app shows. It is about 100 lines of plain Java (`auth.domain.Totp`, tested against
the RFC vectors), so no library. The secret is shown once when the role is granted and stored
encrypted with AES-256-GCM under a key derived from the server's HMAC key, so a database leak alone
does not reveal it. A code is accepted once: the last used step is stored and claimed with a
conditional update.

**Staff sign-in** (`POST /api/v1/admin/auth/sign-in`) takes email, password and code. Every failure
gets the same answer, an unknown email still costs a full password hash, failures back off per email,
and the endpoint has its own limit of 10 tries per IP per 15 minutes. Failures on staff accounts are
audited. The answer is a **staff token**: a 30-minute access token with `scope=admin` and the role,
and no refresh token.

**Staff tokens and app tokens never mix.** `/api/v1/admin/**` accepts only staff tokens
(`ROLE_MODERATOR`; the audit log also needs `ROLE_ADMIN`). Every other endpoint refuses staff tokens.
So a stolen staff token cannot post as the moderator in the app, and an app token, even the
moderator's own, never opens the admin API.

**The admin page** is plain HTML, CSS and JavaScript modules under
`backend/src/main/resources/static/admin/`, served by the API at `/admin/`. No build step and no
third-party code. It has its own security chain: GET only, and a content security policy that allows
only its own scripts and styles and calls to this server (images may also come from the media
storage's signed HTTPS URLs). Text from the API is always set as text, never as HTML. The staff token
is kept in `sessionStorage`, gone when the tab closes.

**Immediate revocation: `AccessGate`.** Every access token, app or staff, is checked after its
signature by a validator that asks whether the account still exists, is not deleted and is not
banned, and, for a staff token, still holds the claimed role or a higher one. Answers are cached per
account for 30 seconds (Caffeine). A ban or deletion in this process clears the account's entry at
once, both inside the transaction and after it commits, so the next request is refused. A ban also
revokes every refresh token (`revoke_reason = BANNED`).

## Alternatives considered

- **A managed identity provider with MFA** (Auth0, Cognito, Cloudflare Access). Costs money per user
  or adds a dependency on an outside service for the most sensitive login. Cloudflare Access (free for
  small teams) is still a good extra layer in front of `/admin/` in production; noted for Phase 6.
- **SMS or email codes.** SMS costs money and is weak against SIM swaps; email codes share a failure
  point with password reset.
- **A separate admin app** (another origin, its own build). More to deploy and keep patched; the page
  is small enough to live with the API under a strict CSP.
- **A token deny-list or "sessions valid after" timestamp in each token's check without a cache.**
  Equivalent, but one database lookup per request. The cache costs one lookup per active account per
  30 seconds.
- **Short access tokens (1 minute) instead of a check.** More refresh traffic and still not immediate.

## Consequences

- With more than one API process, a ban made in one is noticed by the others within 30 seconds
  (`liftboard.auth.access-check-ttl`). There is one API process today.
- Revoking a staff role from the command line runs in another process, so the API notices within the
  same 30 seconds. Banning the staff account (from the admin page) is immediate.
- A moderator signs in again with password and code every 30 minutes. Acceptable for a small team.
- The admin page is reachable on the public API host. Its API needs a staff token, so this is a
  second line, but before launch consider limiting `/admin` by IP or putting Cloudflare Access in
  front of it (Phase 6). Phase 6 added an IP allow-list in Caddy (`LIFTBOARD_ADMIN_ALLOWED_IPS`;
  nobody when unset).
- Staff accounts are normal accounts. A moderator can use a separate account for staff work if they
  want their lifting account kept apart.
