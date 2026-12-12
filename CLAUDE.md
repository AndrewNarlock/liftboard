# LiftBoard: instructions for Claude Code

LiftBoard (working name) is a mobile app where lifters log lifts at real gyms and compete on per-gym leaderboards, like Strava segments for lifting. Each gym has a Verified board (lift has an approved video) and an Unverified board, a map of gyms, a feed, follows and friends, and an optional Premium subscription that unlocks verification.

## Read this first

The full build plan is in `docs/PLAN.md`. Read it before doing anything. Sections 12 to 17 were added later and win over sections 2 to 11 wherever they conflict (low-cost hosting, secure lift videos, follows and friends, subscription, upload rules, ranking by weight).

## How to work

- Build one phase at a time, in the order in section 10 of `docs/PLAN.md` (Phase 0 to Phase 8). Do only the phase the user names. Do not start the next phase.
- Current phase: Phase 6, started 2026-12-02. Done: section 16.1 (photo posts removed, profile picture uploads switched off), the redesign and the ranking-by-weight review below. On 2026-12-04 the user started hardening with **free work only: pause at the deployment** (no server, domain, store accounts, paid services or penetration test until they say so). Done that day: support email in the suspended message and ban email, an `/admin` IP allow-list and the real client IP behind Cloudflare in the Caddyfile, scanner fixes, the outage and leaked-secret runbooks, privacy policy and terms drafts (`docs/legal/`), and `docs/store-checklist.md`. On 2026-12-06 the user asked for levels, XP and achievements (PLAN section 18, ADR 0021): the user approved the 59-badge list (renaming the verified first place to "Champion"), turned down a 2x XP booster for now, and asked for an achievements page off the profile with a 3-badge showcase under the name. Built, phone-tested ("it works I like it"), committed and pushed the same day, with the Inbox count fix, tiered badge looks (shimmer on platinum) and follow counts above the badges. Fancier badge art (react-native-svg, needs a new dev build) is deferred; the user may upgrade the badges later. On 2026-12-07 the user asked for a private workout tracker (PLAN section 19, ADR 0022): a Tracker button under the follow counts on your own profile swaps the bar's Map and Feed for Routines and Calendar; routines as templates, saved exercises, workouts on a month calendar; 4 routines free, 50 with Premium (everyone is free until Phase 8). Built and tested 2026-12-07; the user tried it on the phone and it was committed and pushed 2026-12-12. Open: boards were slower than the Phase 3 load test on the seed (p95 179 ms at 20 clients), to investigate; ZAP and the full Trivy scan run in GitHub Actions; the release report. The mobile redesign the user chose (map first, plate colors, bottom tabs, light and dark themes with a Theme setting; ADR 0019) was built on 2026-12-02 and phone-tested 2026-12-03 ("it looks nice"). From that review (2026-12-03, PLAN section 17, ADR 0020): boards rank by the weight lifted then reps, overhead press removed, the open board is everyone, a "My bracket" filter, the "Beat this" card follows the board's filters, and a flashy first-place card. The user phone-tested all of it on 2026-12-03 ("it all looks good"); committed and pushed 2026-12-03.
- Phase 5 (moderation and notifications) is done and committed (2026-12-02): reports, the slur and spam filter, the admin page with a TOTP second factor, reversible bans that end sessions at once, the audit trail, and notifications with batched pushes (ADRs 0015 to 0017). The user phone-tested it, together with the Phase 4 post audience change (ADR 0014), on 2026-12-02. In-app notifications were confirmed; real pushes to a phone are tested at the very end, after Phase 8. Appeals stay email-only; in Phase 6 add the support email to the "suspended" message. Phase 4 (feed and social) was phone-tested 2026-11-27. Upload rules (ADR 0018, decided 2026-12-02): lift videos are the only upload, for Premium only; no creator subscriptions. See the end of `README.md` for how to start a phase.
- Every feature ships with tests in the same commit. A feature without tests is not done.
- Never disable a security check, lint rule or test to make something pass. Fix the cause.
- No secrets in the repo, ever. Keep `.env.example` with placeholders only.
- Conventional Commits, small pull requests, one concern each.
- Record every significant technical decision as a short ADR in `docs/adr/` (copy `docs/adr/0000-template.md`).
- Ask before adding a paid service or any dependency that is not in section 2 of the plan.
- Public methods get Javadoc or TSDoc. Every folder with more than three files gets a short `README.md` saying what lives there.
- At the end of each phase, run all tests, update the docs, and report what is done, what deviated from the plan, and any open risks.

## Stack (details in the plan)

- Mobile: React Native with Expo, TypeScript, Expo Router, TanStack Query, Zustand
- Backend: Java 21, Spring Boot 4.1 (not 3, which lost free security support in June 2026; see `docs/adr/0001`), Spring Security, Spring Data JPA, Flyway, Gradle
- Data: PostgreSQL 16 with PostGIS (Redis is optional and comes later), Cloudflare R2 for media
- Hosting: one small server with Docker Compose behind Cloudflare's free plan, no AWS and no Terraform

## Folder layout

```
backend/   Java Spring Boot API and worker, organized by feature
mobile/    Expo app
infra/     Docker Compose files and the deploy script
tools/     API type generator, gym import script, seed data generator, load tests
docs/      PLAN.md, architecture, security, api/openapi.json, adr/, runbooks/
```

## Security reminders

The app stores birth dates, body measurements, location and videos. Treat all of it as sensitive. Never return another user's birth date, exact weight or height. Check ownership on every user-owned object. Decide who is a subscriber on the server only, from verified store data.

## Commands

- Backend fast tests (no database): `cd backend && ./gradlew test`
- Backend everything (needs Docker, or `LIFTBOARD_TEST_DB_URL`; see `backend/README.md`): `./gradlew check`
- Mobile: `cd mobile && npm run typecheck && npm run lint && npm run test:ci`
- After an API change: `./gradlew integrationTest -PupdateOpenApi`, then `npm run generate:api` in `mobile/`
- Add mobile packages with `npx expo install <name>` so versions match the Expo SDK
