# leaderboard/domain

Plain rules and values for the boards. No database, no framework, so every rule has fast unit tests.

| File | Role |
| --- | --- |
| `Brackets` | Age group for an age, weight class for a body weight; the weight-class table lives here |
| `AgeGroup`, `WeightClass` | The brackets themselves |
| `BoardType` | Squat, bench, deadlift, and their total |
| `TimeRange` | All time, this year, this month (UTC) |
| `BoardQuery` | Which board: gym, board, tier, filters, viewer |
| `BoardEntry`, `BoardPage`, `BoardCursor` | Rows, pages, and the keyset cursor between pages |
| `RecordHolder`, `HeldRecord` | First place at a gym; records a lifter holds |
| `BeatThis` | Where a lifter stands on a board, with its filters, and the sets that would take first place |
| `LeaderboardStore` | Where rankings come from. `repository/SqlLeaderboardStore` is the implementation (docs/adr/0010) |
| `SliceBest` | A lifter's best (heaviest, then most reps) for one gym, lift and tier, for finding who they just passed |
