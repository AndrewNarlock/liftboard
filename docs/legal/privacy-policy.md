# LiftBoard Privacy Policy

> **DRAFT, not yet in force.** Written in Phase 6 from what the app actually does (December 2026).
> Before launch: fill in every `[BRACKETED]` item, have a lawyer review it for the countries where
> the app will be offered, publish it at a public URL, and link it from the app and both store
> listings. Update it in the same pull request as any change to what data is collected or shared
> (see `docs/security.md`). "LiftBoard" is a working name.

Effective date: [DATE]

LiftBoard ("we", "us") is run by [OPERATOR LEGAL NAME], [ADDRESS]. This policy explains what the
LiftBoard app and service collect, why, who we share it with, and the choices you have. Questions:
[SUPPORT EMAIL].

## The short version

- You need to be 18 or older to use LiftBoard.
- Your birth date, height and body weight are never shown to anyone else. Others see at most an age
  group (such as 25-29) and a weight class on gym leaderboards, and you can hide even those.
- Your phone's location is used to find gyms near you and to check that a lift was logged at the gym.
  It is not stored.
- We do not sell your data, show ads, or use advertising trackers.
- You can download all your data and delete your account from inside the app at any time.

## What we collect and why

| What | Why | Who can see it |
| --- | --- | --- |
| **Email address** | Signing in, sign-up and password-reset codes, important account messages | Only you and us |
| **Password** | Signing in. We store only a one-way hash, never the password itself | No one |
| **Sign in with Apple or Google** | If you choose it: an account identifier from Apple or Google, and the email they give us | Only you and us |
| **Username, display name, bio** | Your public identity in the app | Everyone (see "Followers-only profiles" below) |
| **Birth date** | Checking you are 18 or older, and placing you in an age group on leaderboards | Only you. Others see at most your age group |
| **Division (men, women or open)** | Leaderboard divisions | Shown next to your lifts on leaderboards |
| **Height and body weight history** | Weight classes on leaderboards, and your own progress | Only you. Others see at most your weight class |
| **Lifts** (gym, lift, weight, reps, date, and your age, body weight and division at the time) | Gym leaderboards, records, your history and progress | Your lifts appear on that gym's leaderboard and your profile. Others never see the age or body weight stored with a lift, only the age group and weight class |
| **Posts, comments, likes, follows, follow requests, blocks** | The social features | Posts and comments: whoever your settings allow. Blocks: only you |
| **Reports you make** | Moderation | Only our moderators. The person you report is never told who reported them |
| **Gym suggestions and corrections** | Keeping the gym list accurate | Only our moderators |
| **Location** (only while the app is open, only if you allow it) | Showing gyms near you; checking whether a lift was logged within 300 m of the gym; the "Nearby" feed | No one. It is sent with that one request and not stored or logged. For a lift we keep only a yes/no "logged far from the gym" flag, which moderators can see |
| **Push notification token** | Sending you notifications you have turned on | Only us and the push services (below) |
| **Device and session details** (device name or app version, sign-in times) | Keeping your account secure, showing your signed-in sessions | Only you and us |
| **IP address** | Preventing abuse (rate limits) and security investigations | Only us. Rate limits keep it in memory for minutes. Our security log stores it only in a scrambled (keyed hash) form |
| **Technical logs** (which feature was used, errors, timings, a request id) | Running and fixing the service | Only us. Logs contain an internal user id, never your email, password, codes or body measurements |

We do not collect your contacts, photos, health-app data, precise background location, or
advertising identifiers. Profile pictures and photo posts are switched off.

**Videos (coming later).** A future version will let Premium subscribers upload a lift video for
verification. This policy will be updated before that launches.

## Leaderboards and visibility

- If "Appear on gym leaderboards" is on (the default), your username, display name, division, and
  (unless you turn on "Hide body stats") your age group and weight class appear next to your best
  lifts on the leaderboards of gyms where you log lifts. Anyone using the app can see leaderboards.
  Turning the setting off removes you from every leaderboard at once.
- "Hide body stats" hides your age group and weight class on leaderboards and leaves you out of
  age-group and weight-class boards.
- **Followers-only profiles.** If you make your profile followers-only, only your username, display
  name and follower counts are visible to people you have not approved. Your lift history, stats and
  posts are hidden from them. **Your leaderboard entries still show** while "Appear on gym
  leaderboards" is on.
- Posts "for everyone" are placed at a gym you choose, never at your current position.

## Who we share data with

We share data only with the services that run LiftBoard for us, and only what each needs:

| Service | What it receives | Why |
| --- | --- | --- |
| [HOSTING PROVIDER], [COUNTRY] | Everything above, stored on our server | Hosting the service and database |
| Cloudflare | All traffic to our servers passes through it; stored files and encrypted backups | Security, encryption in transit, storage |
| [EMAIL PROVIDER] | Your email address and the messages we send you | Delivering sign-in codes and account emails |
| Expo, Apple and Google push services | Your push token and the notification text | Delivering notifications |
| Apple and Google sign-in | Only if you use them | Signing in |
| OpenFreeMap (map tiles) | Your phone requests map images directly, so it sees your IP address and the map area on screen | Showing the map |

We may disclose information if the law requires it, to protect people's safety, or to enforce our
Terms. If LiftBoard is sold or merged, your data would pass to the new owner under this policy, and
we would tell you first.

We do not sell or rent personal data, and we do not share it for advertising.

## How long we keep it

- **While your account exists**, we keep your data so the service works.
- **When you delete your account** (Settings > Delete account), your email, profile details, sign-in
  methods, sessions, body-weight history, lifts, records, posts, comments, likes, follows, blocks,
  reports, notifications and push tokens are deleted immediately, and you disappear from
  leaderboards, profiles and feeds. An empty placeholder of the account, with no personal details,
  is removed after 30 days.
- **Backups** are encrypted and kept for [N] days, then deleted; deleted accounts disappear from
  backups when those backups expire.
- **Security log** entries (for example sign-ins to staff accounts, moderation actions) are kept for
  [N] [months/years] to investigate abuse. They identify accounts by internal id and never contain
  your password or location.
- **Moderation**: if your account is banned, your data is hidden, not deleted, so a mistaken ban can
  be reversed. You can still ask us to delete it.

## Your choices and rights

In the app you can, at any time:

- see and correct your profile, birth date, division, height and body weight (Settings);
- download a copy of everything stored about your account (Settings > Download my data);
- delete your account (Settings > Delete account);
- make your profile followers-only, hide your body stats, or leave the leaderboards;
- block people, and turn off notifications or location access (in your phone's settings).

Depending on where you live (for example the EU, UK or California), you may also have the right to
object to or restrict some processing, and to complain to your data protection authority. Write to
[SUPPORT EMAIL]; we answer within 30 days.

**Legal bases (EU and UK).** We process data to provide the service you signed up for (contract),
to keep it safe and prevent abuse (legitimate interests), and where you allow it, such as location
and notifications (consent, which you can withdraw in your phone's settings).

## Security

Passwords are hashed, connections are encrypted, sessions can be ended from any device, staff need a
second factor, and every moderator action is logged. No service is perfectly secure; if a breach
affects your personal data, we will tell you and the authorities as the law requires.

## Children

LiftBoard is for people 18 and over. We do not knowingly collect data from anyone younger. If you
believe someone under 18 has an account, write to [SUPPORT EMAIL] and we will delete it.

## International transfers

Our servers are in [COUNTRY]. If you use LiftBoard from elsewhere, your data is transferred there,
with the safeguards the law requires [describe, for example Standard Contractual Clauses].

## Changes

If we change this policy, we will update the date at the top and, for important changes, tell you in
the app before they take effect.

## Contact

[OPERATOR LEGAL NAME], [ADDRESS], [SUPPORT EMAIL].
