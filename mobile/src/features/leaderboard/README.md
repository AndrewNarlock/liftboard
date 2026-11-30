# features/leaderboard

Gym boards, the "Beat this" card, record holders and lifter stats (docs/PLAN.md section 5.3).

| File | Role |
| --- | --- |
| `leaderboardApi.ts` | Calls to `/gyms/{id}/leaderboard`, `/beat-this`, `/gyms/{id}/records`, `/leaderboard/options`, `/users/{username}/lift-stats` |
| `useLeaderboard.ts` | Queries; every key starts with `leaderboard`, so logging a lift can refresh them all |
| `labels.ts` | Names for boards, age groups and time ranges; ordinals |
| `GymBoard.tsx` | The board on a gym page: board picker, filters, "Beat this", rows, "Show more", your own place |
| `BoardRowView.tsx` | One row; tapping it opens the lifter's profile, unless the server marks it not openable (a blocked lifter) |
| `BeatThisCard.tsx` | The number to beat in your own bracket |
| `GymRecordsSummary.tsx` | First place per lift, for the map panel and the gym page |
| `LifterStatsView.tsx`, `ProgressChart.tsx` | Bests, records held and a progress chart, on profiles |

The Verified tab shows only when the server's `verifiedBoardEnabled` flag is on (Phase 7).
