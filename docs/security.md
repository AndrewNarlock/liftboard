# Security and privacy

What LiftBoard protects, who might attack it, and how each risk is handled. Targets: OWASP API
Security Top 10, OWASP ASVS Level 2 for the backend, OWASP MASVS Level 1 for the app
(docs/PLAN.md section 7). Keep this file current: a change that adds an asset, an entry point or a
control updates it in the same pull request.

Status legend: **done** (built and tested), **planned** (phase named), **accepted** (a known risk we
live with for now, with the reason).

## 1. Assets

| Asset | Where it lives | Why it matters |
| --- | --- | --- |
| Account credentials | `auth_identities.password_hash` (Argon2id), Apple and Google subjects | Account takeover |
| Sessions | Refresh tokens (hash only) in `refresh_tokens`; access tokens on the phone | Impersonation |
| Email addresses | `users.email` | Personal data; enables phishing and account recovery attacks |
| Birth date, height, body weight | `users`, `body_weight_log` | Sensitive personal data; never shown to other users |
| Location | Lift check-ins (Phase 3), gym searches | Reveals where a person trains and when |
| Profile pictures (switched off for now) and lift videos (Phase 7) | R2 buckets `quarantine` and `media` | Personal images; abuse material risk |
| Signing keys and secrets | Server `.env` (root only), GitHub Actions secrets | Forge tokens, read storage, send mail |
| Leaderboard integrity | `lifts`, `gym_records` (Phase 3) | The product's value; cheating |
| Staff access | `staff_members` (role, TOTP secret encrypted), staff tokens | Hide anyone's content, ban anyone, read the audit log |
| Reports | `reports` | Who reported whom; retaliation if leaked |
| Push tokens | `push_tokens` | Send pushes to someone's phone |
| Notifications | `notifications` | Who interacts with whom; comment text |
| Workout tracker | `exercises`, `routines`, `workouts` and their set tables | Private training history; never shown to anyone else |

## 2. Who might attack, and how

| Actor | Goal | Main entry points |
| --- | --- | --- |
| Credential stuffer | Take over accounts with leaked passwords | `POST /auth/login` |
| Account enumerator | Learn who uses the app, for phishing or stalking | Signup, login, password reset |
| Curious or hostile user | Read or change another user's data by changing an id | Every endpoint with an id |
| Stalker | Find where someone trains, their age or weight | Profiles, leaderboards, feed |
| Token thief | Reuse a stolen refresh token | `POST /auth/refresh` |
| Malicious uploader | Hide GPS data, exploit an image parser, store illegal content | Media uploads |
| Cheater | Fake lifts to top a board | Lift logging (Phase 3), videos (Phase 7) |
| Server intruder | Read the database or secrets | SSH, Docker, dependencies |
| Spammer or harasser | Flood posts and comments, abuse people, get content taken down by mass reports | Posts, comments, usernames, reports |
| Rogue or hijacked moderator | Hide or ban people, read reports | Admin page, staff sign-in |

## 3. Controls

### Authentication and sessions (Phase 1)

| Control | Status |
| --- | --- |
| Passwords hashed with Argon2id (19 MiB memory, 2 iterations, 1 lane, 16-byte salt: the OWASP minimum) | done |
| Passwords 10 to 128 characters, rejected if on the bundled common-passwords list or equal to the email or username; no composition rules (NIST SP 800-63B) | done |
| Access tokens: signed JWT (HS256, 256-bit key from the server environment), 15 minutes, checked for issuer, audience and expiry | done |
| Refresh tokens: 256 random bits, stored only as a SHA-256 hash, 30 days, rotated on every use | done |
| Refresh token families: reusing a rotated token revokes the whole family and writes `REFRESH_TOKEN_REUSE` to the audit log | done |
| Password reset and logout-everywhere revoke every session of the account | done |
| Email ownership proven before an account exists: signup creates a pending request, and the account is created only after the 6-digit emailed code is entered | done |
| Codes (signup and password reset): 6 digits, 15 minutes, single use, 5 wrong attempts and the code is dead, stored as an HMAC with a server-side key so a database leak does not reveal them | done |
| No account enumeration: signup and password reset always answer `202`; login failures always answer the same `401`; login for an unknown email still runs a hash check so timing matches; per-email back-off applies whether or not the account exists | done |
| Rate limits per IP and per email on signup, login, code entry, password reset and refresh, with exponential back-off after repeated login failures | done |
| Sign in with Apple and Google: ID token signature checked against the provider's published keys, plus issuer, audience, expiry, and (Apple) the nonce; Google email must be verified | done |
| No automatic linking of a social login to an existing password account with the same email (prevents takeover through a provider account) | done |
| On the phone: tokens only in the iOS Keychain or Android Keystore through `expo-secure-store`, never in AsyncStorage or logs | done |
| Second factor for moderators and admins: staff sign in with password plus a TOTP code (RFC 6238); a code works once; the secret is shown once and stored AES-256-GCM encrypted under a key derived from the server's HMAC key (ADR 0016) | done |
| Staff sign-in gives the same answer for every failure (unknown email, wrong password or code, not staff, banned), costs a full hash for unknown emails, backs off per email, allows 10 tries per IP per 15 minutes, and audits failures on staff accounts | done |
| Staff roles are granted and revoked only from the server's command line, never through the API, and every change is audited | done |
| Every access token is checked against the account on each request (`AccessGate`): a banned or deleted account, or a staff token whose role was taken away, is refused at once in this process (cached 30 seconds per account otherwise). A ban also revokes every refresh token (ADR 0016; BanIT) | done |
| Per-IP limits use the real client IP: Caddy believes `CF-Connecting-IP` only from Cloudflare's published ranges and replaces `X-Forwarded-For` with that one address, so a caller cannot choose its own IP (checked against a local Caddy in Phase 6) | done in config; verified at deployment |

### Authorization

| Control | Status |
| --- | --- |
| Deny by default: every path is closed unless `SecurityConfig` lists it as public | done |
| The caller's identity comes only from the verified access token, never from an id in the request | done |
| `/users/me/...` endpoints act only on the caller; there is no endpoint that edits another user | done |
| Every owned-object endpoint has a test that signs in as user B and tries user A's object (expects 404, so existence is not revealed) | done for media uploads (Phase 1), lifts (Phase 3), and posts, comments and record posts of someone else's lift (Phase 4); repeated for every later feature |
| A lift's verification status is set only by server code; the API has no field for it and rejects the unknown field (tested) | done |
| Followers-only profiles hide lift history, stats, posts and follower lists from everyone but their owner and accepted followers (403); a pending request is not enough | done (Phase 4: one parameterized test covers every visibility, follow and block combination, and FeedIT checks the feed's SQL agrees) |
| Followers-only profiles show only the username, display name, avatar and follow counts to others | done |
| A followers-only post is shown only to its author and accepted followers, even on a public profile, and never on Nearby; only public profiles can post for everyone (ADR 0014; FeedIT checks every visibility, follow and audience combination against `Audience.canSeePost`) | done |
| A post for everyone is placed by a gym, never by the user's position, so posting does not reveal where someone is | done |
| A block in either direction makes each person a 404 to the other on every profile, list, post, comment, like, follow and search endpoint; the blocked person cannot tell (BlockIT checks every endpoint both ways). Gym boards keep the row but mark it not openable (ADR 0012) | done |
| Comments can be deleted only by their author or the post's author; posts only by their author | done |
| Follow limits: 200 follows and 50 requests a day per account; a declined request cannot be resent for 30 days (stored, so it survives restarts) | done |
| Posts (30 a day), comments (120 an hour) and likes (600 an hour) are rate limited per account | done |
| Moderator and admin roles: `/api/v1/admin/**` takes only staff tokens (30 minutes, no refresh token); the audit log needs the admin role; every other endpoint refuses staff tokens, so staff powers stay on the admin page and an app token never reaches it (SecurityConfigTest, StaffAccessIT) | done |
| Every moderator action is written to the audit log with the moderator as actor, in the same transaction as the change (ModerationIT checks every action) | done |
| The admin page and `/api/v1/admin/**` answer only from the addresses in `LIFTBOARD_ADMIN_ALLOWED_IPS` (Caddy; nobody when unset), so the staff sign-in is out of reach of everyone else | done in config; verified at deployment |
| The admin page is static files served with its own policy: GET only, `script-src 'self'`, `connect-src 'self'`, no framing; text from the API is set as text, never HTML; the staff token lives in `sessionStorage` | done |
| Reports: a post, comment or lift only by someone who can see it; a profile by username even across a block; one per reporter and target; 30 a day per account; the reported person is never told who reported | done |
| A post or comment reported by three different people is hidden until a moderator looks; a moderator's dismissal stops further automatic hiding (ADR 0015) | done |
| A ban hides the account's profile, posts, comments, board rows and notifications from everyone; the person learns of it only after entering the right password (`ACCOUNT_SUSPENDED`); that message and the ban email name the support address (`LIFTBOARD_SUPPORT_EMAIL`) for appeals | done |
| Notifications: only the recipient reads them; ones whose actor was since blocked, banned or deleted are left out; your own actions never notify you | done |
| Push devices: an Expo token is registered only for the caller and removed only by its owner (or when Expo says it is gone); tokens are never in the data export | done |

### Input and output

| Control | Status |
| --- | --- |
| Bean Validation on every request body, with explicit maximum lengths; unknown JSON fields rejected | done |
| Parameterized queries only (Spring Data JPA, `JdbcTemplate` with bind parameters) | done |
| DTOs only in responses; ArchUnit fails the build if a controller touches an entity | done |
| One error format (RFC 9457), never a stack trace, SQL or class name | done |
| Text fields: control characters stripped and length-checked on input; the app renders text as plain text, never HTML | done |
| Security headers on every response: HSTS, CSP `default-src 'none'`, frame denial, no referrer, cross-origin isolation (CORP, COOP, COEP) | done |

### Uploads and media

| Control | Status |
| --- | --- |
| Uploads go straight to storage through a pre-signed URL that expires in 5 minutes, names one object key, and signs the content type and exact length | done |
| An upload is tied to the user who requested it; finishing someone else's upload returns 404 | done |
| Avatars are re-encoded on the server: size checked, real image type checked from the file's bytes, dimensions checked before decoding (no decompression bombs), cropped square to 512 px and written as a new JPEG with no metadata (removes GPS and camera data) | done |
| No user images are shown at launch: photo posts are removed, and profile picture uploads are refused by a server setting (`liftboard.media.avatars-enabled=false`, not settable from the environment) until each picture is scanned before it shows; the app has no photo picker and asks for no photo permission (docs/adr/0018) | done (Phase 6) |
| Uploads land in a private `quarantine` area and only the re-encoded file reaches `media` | done |
| Files served only through short-lived signed URLs; buckets are private | done |
| Local development stores files on disk behind HMAC-signed URLs; that controller exists only when `liftboard.media.storage=local`, which production refuses | done |
| Videos: sandboxed transcoding, scanning and human review | planned, Phase 7 |

### Data protection and privacy

| Control | Status |
| --- | --- |
| Birth date, height and body weight are returned only to their owner | done |
| Account deletion in the app: personal fields are wiped, sign-in methods, sessions, weight history and the avatar are deleted immediately, and the remaining row is purged after 30 days by the worker | done |
| Data export in the app: one JSON document with everything stored about the account | done |
| Logs carry user ids, never emails, tokens, codes or body data. In local development only, emailed codes are written to the log so you can sign up without a mail server; production refuses that mode | done |
| IP addresses in the audit log are stored as an HMAC, not in the clear | done |
| The audit log is append-only: a database trigger rejects updates and deletes | done |
| TLS 1.2+ (Cloudflare and Caddy), HSTS | done in config; verified at deployment |
| Database and bucket encryption at rest | planned, Phase 6 (provider settings) |
| Privacy policy and terms | planned, Phase 6 |
| The user's location stays on the phone, except that search sends it with that one request to rank nearby gyms; the API never stores or logs it. The app asks only for "while using the app" permission, never background location | done |
| Gym suggestions and reports are personal data: included in the export and deleted with the account | done |
| Lifts keep the lifter's age, body weight and division at the time; others see only the age group and weight class, never the raw values, and responses carry usernames, not user ids | done |
| "Hide body stats" hides the age group and weight class on board rows, and leaves the lifter out of age-group and weight-class boards so filtering cannot reveal their bracket | done |
| "Appear on gym leaderboards" off removes the lifter from every board and record at once | done |
| A logged lift may carry the phone's position; the server only computes whether it was more than 300 m from the gym and stores that flag, never the position (a test checks the table has no location column) | done |
| Lifts are personal data: included in full in the export and deleted (with the lifter's records) when the account is deleted | done |
| The workout tracker is private: only `/users/me/...` endpoints, every query takes the owner, another user's routine or workout answers 404; its exercises, routines and workouts are in the export and deleted with the account (ADR 0022) | done |
| At most 20 lifts per lifter in 24 hours, counted in the database under a per-user lock | done |
| Posts, comments, likes, follows, requests and blocks are personal data: included in the export and deleted when the account is deleted (other people's counts are recounted) | done |
| The Nearby feed may send the phone's position with that one request, only if the app already has permission (it never asks for it there); the API never stores or logs it. Without it, the server uses the gym of the latest lift | done |
| Follow suggestions leave out followers-only profiles and lifters who turned off "appear on gym leaderboards", so a suggestion never reveals where a private lifter trains | done |

### Infrastructure and supply chain

See docs/PLAN.md section 12 for server hardening. In the repository today:

| Control | Status |
| --- | --- |
| No secrets in the repo; `.env.example` holds placeholders; gitleaks scans every push | done |
| Signing keys are required in production and the API refuses to start without them; development generates throwaway keys at startup | done |
| Semgrep, Trivy, npm audit on every push; OWASP Dependency-Check and ZAP weekly, nightly from public launch (weekly keeps a private repository inside the free Actions minutes) | done |
| Health checks on an internal port that is never published | done |
| Actions pinned to commit hashes; Dependabot monthly for minor and patch updates | done |

## 4. Known gaps and open risks

- **Map tiles come from OpenFreeMap**, a free service with no guarantee. Each phone fetches tiles
  from it directly, so OpenFreeMap sees the phone's IP address and the map area it shows (the same
  as any map provider). If it changes terms or goes down, switch `EXPO_PUBLIC_MAP_STYLE_URL`
  (ADR 0008).
- **OpenStreetMap licence (ODbL).** Attribution is shown. Whether our gym table is a derivative
  database that must be shared goes to the legal review before launch (ADR 0008).
- **The admin allow-list depends on fixed addresses.** A moderator on a changing home address must
  update `LIFTBOARD_ADMIN_ALLOWED_IPS`. Cloudflare Access is the alternative if that gets awkward
  (ADR 0016).
- **The access check is cached 30 seconds per account.** A ban made in one API process reaches other
  processes within that time; there is one API process today. Revoking a staff role from the
  command line also takes up to 30 seconds.
- **The text filter is a word list.** It misses new spellings and slurs in other languages; reports
  and moderators cover the rest (ADR 0015).
- **Expo push receipts are not checked**, so tokens that die later are only removed when a send
  reports them (ADR 0017).

- **Unverified lifts are self-reported.** Anyone can log a fake number on the Unverified board; the
  far-from-gym flag is a soft signal (a phone can fake its position). Lifts can be reported, flagged
  lifts wait for a moderator, and a moderator can remove a fake lift (Phase 5); video verification
  comes in Phase 7. The board is labeled Unverified in the app.
- **Followers-only profiles still appear on boards** when "appear on gym leaderboards" is on: the
  board shows username, display name, avatar, division and (unless hidden) bracket. The settings
  screen says so under that switch (ADR 0010); the privacy policy must say it too.

- **Comments by someone in a block are hidden but still counted** in a post's comment count, so a
  count can be higher than the comments shown (ADR 0013).
- **No independent penetration test yet.** Required before public launch (docs/PLAN.md section 11).
- **Rate-limit state lives in memory.** It resets when the API restarts and would not be shared
  between two API instances. Fine for one server; move it to PostgreSQL or Redis before scaling out.
- **Refresh-token races.** If the app sends the same refresh token twice (for example after a lost
  response), the second use counts as reuse and signs the device out. The app sends refreshes one
  at a time to avoid this. Safer than a grace window, at the cost of a rare forced sign-in.
- **Account deletion does not ask for the password again.** A stolen, unlocked phone could delete
  the account. The app asks for confirmation. Revisit if abuse appears.
- **Email change is not built yet.** Users who need it contact support until a later phase adds a
  verified change flow.
