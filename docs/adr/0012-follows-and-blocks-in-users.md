# ADR 0012: Follows and blocks live in the users feature; blocked lifters stay on boards without a link

- Status: accepted
- Date: 2026-11-27

## Context

Phase 4 adds follows, follow requests, friends and blocks (plan sections 5.5 and 14). The plan's
folder sketch (section 3) puts follows in `feed` and blocks in `moderation`. But the rules about
who may see whom are needed by the profile itself (`users`), and by lift history (`lifts`) and stats
(`leaderboard`), which already depend on `users`. If follows lived in `feed` and blocks in
`moderation`, `users` would have to depend on both, while both depend on `users`: a cycle, which
ArchUnit forbids.

The plan also says a blocked person is invisible "everywhere". Gym boards are the one place where
that conflicts with another goal: if a blocked lifter holds a record and disappears from the
blocker's board, the blocker's "Beat this" card shows a number that is not the record.

## Decision

- Follows, requests, declines and blocks are part of `users` (`SocialQueries`, `FollowService`,
  `BlockService`, `PeopleService`, `RelationshipService`). The visibility rules are one pure class,
  `users.domain.Audience`, tested over every combination of profile visibility, follow state and
  block direction.
- A block in either direction makes each person look like an unknown user to the other (404) on
  every profile, list, post, comment, like, follow and search endpoint. The blocked person cannot
  tell they were blocked.
- Gym boards, records and the "Beat this" card keep a blocked lifter's row and name, so ranks stay
  honest, but mark it `canOpenProfile: false` and the app does not link it. The flag is deliberately
  neutral. (Decided by the product owner on 2026-11-27.)
- Friends are derived from two accepted follows, never stored. Counts are columns on `users` that
  the User entity does not map (so a profile save cannot overwrite them), recounted by the outbox
  (`follow.changed`) and repaired nightly.
- Endpoints name lifters by username, as the rest of the API does: `/users/{username}/follow`,
  `/users/me/follow-requests/{username}/accept`, `/users/me/followers/{username}`. `/users/search`
  and `/users/suggestions` are literal paths, so `search` and `suggestions` are now reserved usernames.
- When a followers-only profile becomes public, its waiting requests are accepted.
- Moderation (Phase 5) keeps reports, bans and admin actions; it will read blocks through
  `RelationshipService`.

## Alternatives considered

- **A separate `social` feature.** Cleaner name, but `users` would still need its rules for the
  profile endpoint, so it would need an interface in `users` implemented by `social` (dependency
  inversion) for little gain.
- **Remove blocked lifters from boards.** Fully invisible, but ranks and "Beat this" targets would be
  wrong for the blocker. Rejected by the product owner.
- **Mask the row as "Hidden lifter".** Honest numbers, but the product owner preferred to keep names.
- **Store friendships.** A second table to keep in step for no faster query.

## Consequences

- One place decides visibility in Java; the feed applies the same rule in SQL for many authors at
  once (ADR 0013), and an integration test checks the two agree.
- The `users` feature grows; its README lists the parts.
- Daily follow limits use the in-memory rate limiter, so a restart forgets them (the same trade-off
  as login limits in docs/security.md). Declines are stored, so the 30-day rule survives restarts.
- The nightly recount can, in a rare race with a live follow, write a count that is one step old;
  the next follow change or the next night corrects it.
