# leaderboard/service

| Class | Role |
| --- | --- |
| `LeaderboardService` | Board pages with filters and the caller's row, "Beat this", gym record holders, filter options, the rank change behind a record post. Marks lifters in a block with the caller as not openable (docs/adr/0012) |
| `LifterStatsService` | A lifter's bests, progress and records held, if the caller may see them |
| `LeaderboardOutboxHandler` | Runs `lift.changed` events: recomputes the lifter's gym record (docs/adr/0011), notifies the lifters they passed (docs/adr/0017), and writes `board.improved` with the number passed and the new rank (docs/adr/0021) |
| `LeaderboardProperties` | Page sizes and the Verified-board flag (`liftboard.leaderboard.*`) |
| `LeaderboardViews` | What the services take and return |
