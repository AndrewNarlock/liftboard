# Store readiness checklist

From docs/PLAN.md section 9 ("Store readiness checklist") and section 12. Status as of 2026-12-04,
Phase 6. **Paused before anything that costs money**: developer accounts, the domain, the server and
the penetration test wait for the owner's go-ahead.

Legend: **done**, **draft** (written, needs owner or lawyer), **blocked** (needs an account, domain or
server first), **todo**.

| Item | Status | Notes |
| --- | --- | --- |
| Apple Developer Program (about $99/year) and Google Play Console (about $25 once) | blocked | Owner's decision; confirm current prices. Play Console asks new personal accounts to run a closed test with testers for a period before production; check the current rule |
| Privacy policy | draft | `docs/legal/privacy-policy.md`. Fill the brackets, lawyer review, publish at a public URL |
| Terms of service | draft | `docs/legal/terms-of-service.md`. Same |
| Links to both inside the app | blocked | Needs the public URLs. Add to the sign-up screen and Settings when they exist |
| Apple privacy labels and Google data-safety form | draft | Answers below. Re-check against the final build before submitting |
| Sign in with Apple | done | Required only because another sign-in is offered alongside; built and tested (Phase 1). Google sign-in is not in the app yet |
| In-app account deletion | done | Settings > Delete account (Phase 1) |
| Account deletion **web link** (Google Play) | todo | Play requires a URL where people can ask for deletion without the app. A page on the help site saying "write to the support address from your account email" meets it |
| User-generated content safeguards | done | Terms with community rules (draft), report on every post, comment, lift and profile, block, a text filter, auto-hiding after three reports, and a moderator queue on the admin page (Phase 5). Apple guideline 1.2 |
| Location permission text | done | Foreground only; the text names every use (gyms and posts nearby, checking a lift is at the gym) and says it is not stored. Updated in Phase 6 |
| Health disclaimer | done | Welcome screen and log-a-lift screen: "not medical or training advice". Terms section 3 |
| Map attribution | done | OpenFreeMap and OpenStreetMap on the map; "Gym data © OpenStreetMap contributors" on gym pages. ODbL question goes to the lawyer (security.md) |
| Support email | blocked | `LIFTBOARD_SUPPORT_EMAIL` is wired into the ban email and suspended message (Phase 6). Needs a mailbox, ideally on the app's domain |
| Help site (support URL, privacy, terms, deletion page) | blocked | Needs the domain. Free options: static pages served by the API, or a free static host |
| Review account | todo | See "Review account" below |
| Age rating | todo | 18+ by our own rule. Answer the questionnaires honestly: user-generated content, no gambling, no mature content allowed |
| Crash-free sessions above 99.5% | blocked | Measured on the TestFlight and Play test builds. App Store Connect and Play Console show crash rates for free; Sentry (free plan, section 2) adds detail and needs an account |
| Store listing: name, subtitle, description, keywords, screenshots, icon | todo | Needs the final name (open decision in section 11) |
| Export compliance (Apple) | todo | Uses only standard HTTPS encryption: set `ITSAppUsesNonExemptEncryption` to false in the build |

## Apple App Privacy answers (draft)

Data is **not used for tracking** and there are **no third-party advertising or analytics SDKs**.
Every type below is **linked to the user's identity** and used for **App Functionality** only.

| Apple category | Data type | Collected? |
| --- | --- | --- |
| Contact Info | Email Address | Yes |
| Contact Info | Name | Yes (display name, optional) |
| Health & Fitness | Health | Yes: height and body weight (weight classes) |
| Health & Fitness | Fitness | Yes: lifts |
| Location | Precise Location | Declare yes, to be safe. It is sent only with a request and not stored, which Apple's definition may treat as not collected, but the far-from-gym flag is derived from it |
| User Content | Other User Content | Yes: posts, comments, bio |
| User Content | Customer Support | Yes, if people email support |
| Identifiers | User ID | Yes: username and internal account id |
| Other Data | Other Data Types | Yes: birth date (age check, age groups) and division |
| Diagnostics | Crash Data, Performance Data | No today. **Yes** if Sentry is added |
| Usage Data, Browsing History, Search History, Purchases, Financial Info, Contacts, Sensitive Info | | No. Purchases becomes yes with Premium (Phase 8) |

## Google Play data-safety answers (draft)

- Data is encrypted in transit: **yes**. Users can request deletion: **yes** (in the app, plus the
  web link above). Data shared with third parties: **no** (service providers acting for us do not
  count as sharing under Google's definitions).
- Collected, all for **App functionality** (plus **Account management** for email and IDs), none
  optional except where noted:

| Google category | Types |
| --- | --- |
| Personal info | Email address; Name (optional); User IDs; Other info (birth date, division) |
| Health and fitness | Health info (height, body weight); Fitness info (lifts) |
| Location | Approximate and Precise location: optional, **processed ephemerally** |
| App activity | Other user-generated content (posts, comments, bio); Other actions (likes, follows, reports) |
| Device or other IDs | Yes: the push notification token |
| App info and performance | Crash logs and diagnostics: no today, **yes** if Sentry is added |

## Review account

Apple's reviewers need to sign in and see the app working, probably far from the launch city.

- Create one normal account on production (for example `review_liftboard`) with a strong password,
  a plausible profile and a body weight, and log a few real lifts at one launch gym. **Never add fake
  lifters or seed data to production boards** (section 11); the review account's own lifts are real
  entries by that account and can be removed after review.
- In the review notes: the email and password, that the map opens near the reviewer, and the name of
  the launch gym to search for so they can see a populated leaderboard.
- Remove the account's lifts from the boards after approval, or keep the account for later reviews
  with "Appear on gym leaderboards" off.
