# leaderboard/service

| Class | Role |
| --- | --- |
| `LeaderboardService` | Board pages with filters and the caller's row, "Beat this", gym record holders, filter options |
| `LifterStatsService` | A lifter's bests, progress and records held, if the caller may see them |
| `LeaderboardOutboxHandler` | Runs `lift.changed` events: recomputes the lifter's gym record (docs/adr/0011) |
| `LeaderboardProperties` | Page sizes and the Verified-board flag (`liftboard.leaderboard.*`) |
| `LeaderboardViews` | What the services take and return |
