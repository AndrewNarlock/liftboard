# leaderboard/domain

Plain rules and values for the boards. No database, no framework, so every rule has fast unit tests.

| File | Role |
| --- | --- |
| `Brackets` | Age group for an age, weight class for a body weight; the weight-class table lives here |
| `AgeGroup`, `WeightClass` | The brackets themselves |
| `BoardType` | Squat, bench, deadlift, overhead press, and the total of the first three |
| `TimeRange` | All time, this year, this month (UTC) |
| `BoardQuery` | Which board: gym, board, tier, filters, viewer |
| `BoardEntry`, `BoardPage`, `BoardCursor` | Rows, pages, and the keyset cursor between pages |
| `RecordHolder`, `HeldRecord` | First place at a gym; records a lifter holds |
| `BeatThis` | What a lifter needs to take first place in their bracket |
| `LeaderboardStore` | Where rankings come from. `repository/SqlLeaderboardStore` is the implementation (docs/adr/0010) |
| `SliceBest` | A lifter's best for one gym, lift and tier, for finding who they just passed |
