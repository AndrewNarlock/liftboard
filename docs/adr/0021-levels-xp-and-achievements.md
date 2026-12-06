# ADR 0021: Levels, XP and achievements in a `progress` feature

- Status: accepted
- Date: 2026-12-06

## Context

The owner wants lifters to come back: a badge for each achievement, a level on every profile
(up to 999, each level costing more), XP for logging lifts and big XP for achievements, and a
showcase of 3 badges under the name. The owner approved the list in docs/PLAN.md section 18 on
2026-12-06 and turned down a 2x XP booster for now. XP must not be farmable, must be decided only
on the server, and must follow lifts when they are deleted or removed by a moderator. Plate
badges reveal lift weights, so they follow profile privacy.

## Decision

- A new feature package, **`progress`**, owns levels, XP and achievements. Nothing depends on it.
  It reads other features' tables with read-only SQL (as `feed` and `leaderboard` already do), uses
  `users` for profile access, `leaderboard` for records held, and `notifications` for unlock
  notices.
- **Levels:** XP from level n to n + 1 is `round(100 + 25 × (n − 1)^1.3)`. `Levels` builds the 999
  thresholds once. A user's `total_xp` and `level` live in `user_progress` with their time zone.
- **XP is a ledger:** `xp_events` has one row per grant, unique on (user, source, source key), so
  a repeated outbox event never pays twice. Taking XP back sets `reversed_at` and subtracts the
  amount. Every change locks the user's `user_progress` row first, so two events for one person
  cannot both pass a daily limit.
- **Lift XP is reconciled, not counted on the fly:** for each `lift.changed` event, the lifter's
  lifts are loaded once (at most 20 a day), and a pure `LiftHistory` works out their local days,
  personal bests, streaks and plate bests. Lifts with no XP yet get it within the daily limits.
  XP whose lift is gone is reversed. The same code backfills existing accounts.
- **Board XP comes from a new event:** when the leaderboard handler sees a lifter's best improve,
  it writes `board.improved` (lift, gym, tier, number passed, all-time rank). `progress` pays the
  pass and first-place XP and checks Overtaker and Podium from it.
- **Achievements are defined in code** (`Achievement` enum: key, name, description, category,
  tier, XP, premium, secret). `AchievementRules` decides them from a `ProgressFacts` snapshot, so
  every rule is a plain unit test. Earned rows are kept in `user_achievements` with the lift that
  unlocked them. A user deleting a lift keeps their badges. A moderator removing one (a new
  `lift.removed` event) takes back the XP and the badges that lift unlocked.
- **King of the Hill:** `first_places` remembers since when someone has held each first place. It
  is synced on each of their events and cleared for others when someone takes first. A daily job
  awards badges for first places held 30 days.
- **Premium achievements** are hidden and not awarded until `liftboard.progress.premium-achievements`
  is switched on (Phase 7). Secret achievements are masked in the API until earned.
- **Notifications:** each unlock adds an `ACHIEVEMENT` notification (switchable push, the same
  daily cap). The badge name is stored on the row, so `notifications` does not need the
  achievement list. Level-ups are only shown in the app.
- **Showcase:** `achievement_showcase` holds up to 3 slots with a foreign key to the earned row, so
  a revoked badge leaves the showcase by itself.
- **Share to feed** opens the post composer with the text filled in; no new post kind.
- **Privacy:** the level is shown with the name. The showcase and achievements follow
  `activityAccess` (followers-only profiles and blocks). No response carries body weight.
  Bodyweight-multiple badges were left out for that reason.

## Alternatives considered

- **Count XP straight from lifts on every read:** no ledger to keep in step, but board passes and
  first places are moments, not state, and could not be counted later.
- **Achievements in a database table:** editable without a release, but rules are code anyway,
  and the API would need an admin screen that nobody asked for.
- **`notifications` reads the achievement list:** would make `progress → leaderboard →
  notifications → progress` a dependency cycle.
- **2x booster after a daily streak:** turned down by the owner for now (injury risk and fake logs).

## Consequences

- Logging a lift costs one extra handler that reads the lifter's history; it runs after the
  request, in the outbox, so the request is not slower.
- Changing an achievement rule or XP amount can be backfilled by re-running reconciliation.
- Level chips on board rows and feed cards need a join on `user_progress`; they come in a second
  step, after the board slowdown from the Phase 6 load test is understood.
- Revisit XP amounts after testers use it.
