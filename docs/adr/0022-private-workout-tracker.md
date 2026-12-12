# ADR 0022: A private workout tracker in a `training` feature, opened from the profile

- Status: accepted
- Date: 2026-12-07

## Context

The owner asked for a workout routine tracker: routines are templates (exercises with a row per
set, weight and reps), exercises are saved so they can be reused in any routine, and a filled-in
routine is saved as a workout to a calendar that shows the current month, with workout days
highlighted and tappable. Free accounts get 4 routines, Premium accounts about 50. The pages must be
basic and easy to use. The owner placed it on the profile, not in a new bottom tab: a Tracker button
under the follow counts, on your own profile only. While it is open, the bottom bar shows Routines
and Calendar in place of Map and Feed. Going back, or tapping another tab, leaves it.

## Decision

- A new feature package, **`training`**, owns exercises, routines and workouts. Nothing depends on
  it and it reads no other feature's tables. It is **private**: every endpoint is under
  `/users/me/...`, every query takes the owner, and another user's routine or workout answers 404
  like one that does not exist. Nothing goes to the feed, boards, notifications or XP.
- **Plain SQL** (`TrainingQueries`, `JdbcClient`) instead of JPA entities, because routines and
  workouts are small nested documents that are replaced whole on save. Tables: `exercises` (rows
  with no owner are the 27 built-in exercises, seeded with fixed ids by V11), `routines`,
  `routine_exercises`, `routine_sets`, `workouts`, `workout_exercises`, `workout_sets`.
- **Workouts keep names.** A workout stores the routine's name and each exercise's name when it is
  saved. Deleting a routine or one of your exercises leaves past workouts readable
  (`routine_id` and `exercise_id` become null). An exercise used by a routine cannot be deleted (409).
- **Limits on the server:** 4 routines free and 50 with Premium (`liftboard.training.*`), 20
  exercises per routine, 10 sets per exercise, 0 to 1000 kg, 1 to 100 reps in a routine and 0 to
  100 in a workout (0 means skipped), 100 own exercises, 10 workouts a day. A per-user advisory lock
  makes limit checks safe when two requests arrive together. Extra routines after Premium ends stay
  usable; only new ones are refused.
- **Premium is decided on the server.** A new `common.account.PremiumStatus` interface answers it.
  Until subscriptions exist (Phase 8) the only implementation, `NoPremiumYet`, says no for everyone,
  so the limit is 4 for all. Phase 8 replaces that class with one that reads verified store data.
- **The day is the phone's.** The app sends the lifter's calendar day (`performedOn`). The server
  accepts 2000-01-01 to tomorrow in UTC, which covers today in every time zone.
- **Draft from last time.** `GET /users/me/routines/{id}/draft` returns the routine's exercises and
  sets, each set starting with the same set of the same exercise from the last workout of that
  routine when it was done, otherwise the routine's numbers (`TrainingRules.draft`). The routine
  itself does not change.
- **Editing a workout** changes its day and sets only; its exercises stay as saved.
- **Account data:** the tracker is a section of the data export and is deleted with the account
  (`TrainingAccountData`).
- **App:** `routines` and `calendar` are tabs in the existing tab navigator, hidden by the custom
  `TabBar` unless one of them is open, when they take the first two places. Their screens have a
  "Profile" back button and handle the Android back button the same way, so backing out leaves the
  tracker. The routine editor, the workout form and the day view open above the tabs. The calendar
  grid is drawn by hand (Sunday first); no new package. Two icons (calendar, clipboard) were drawn
  in the existing style.

## Alternatives considered

- **A new bottom tab ("Train") with a switch between routines and the calendar:** suggested first;
  the owner chose the profile instead.
- **A separate nested navigator for the tracker with its own tab bar:** a cleaner "mode", but a
  second bar and navigator for two screens, and Inbox and You would need copies.
- **JSON columns for a routine's exercises:** simpler writes, but no foreign keys, so a deleted
  exercise could not be blocked or nulled by the database.
- **A calendar package:** an extra dependency for a grid of 35 to 42 cells.
- **XP for workouts:** easy to farm by saving fake workouts; left out for now.

## Consequences

- The tracker works with no Premium code at all; Phase 8 only swaps `NoPremiumYet`.
- The routine limit message on the app reads "Free accounts can have 4 routines"; an upgrade prompt
  can be added when the paywall exists.
- Hidden tabs stay mounted once opened, so the calendar keeps the month you were on until the app
  restarts.
- Revisit: XP or achievements for workouts, charts of an exercise over time, reordering exercises,
  and a timer between sets, if lifters ask.
