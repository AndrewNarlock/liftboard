# features/leaderboard

Gym boards, the "Beat this" card, record holders and lifter stats (docs/PLAN.md sections 5.3 and 17). Boards rank by the weight lifted, then reps (docs/adr/0020).

| File | Role |
| --- | --- |
| `leaderboardApi.ts` | Calls to `/gyms/{id}/leaderboard`, `/beat-this`, `/gyms/{id}/records`, `/leaderboard/options`, `/users/{username}/lift-stats` |
| `useLeaderboard.ts` | Queries; every key starts with `leaderboard`, so logging a lift can refresh them all |
| `labels.ts` | Names for boards, age groups and time ranges; ordinals |
| `GymBoard.tsx` | The board on a gym page: plate discs to pick the board, filter chips and the filters (open is everyone; "My bracket"), "Beat this", first place, rows, "Show more", your own place |
| `LiftPicker.tsx` | `LiftDisc`, a lift drawn as its colored plate, and `LiftPicker`, a row of discs that works as radio buttons |
| `BoardRowView.tsx` | One row: the weight lifted, with the reps and the estimate under it; your own row is tinted with the lift's color. Tapping a row opens the lifter's profile, unless the server marks it not openable (a blocked lifter) |
| `ChampionCard.tsx` | First place on a card in the lift's plate color with a gold medal, picture and name, and a shimmer that stops for reduced motion |
| `BeatThisCard.tsx` | Your place on the board on screen (same filters) and the sets to beat, with "Log a lift here" |
| `GymRecordsSummary.tsx` | First place per lift, one column per plate, for the map panel |
| `LifterStatsView.tsx`, `ProgressChart.tsx` | A tile per lift with the best and a small progress chart, the total, and records held, on profiles |

The Verified tab shows only when the server's `verifiedBoardEnabled` flag is on (Phase 7).
