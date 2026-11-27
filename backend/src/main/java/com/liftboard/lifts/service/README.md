# lifts/service

| Class | Role |
| --- | --- |
| `LiftService` | Log a lift (checks, daily limit, body-weight age, snapshot, outbox event), delete one, list history |
| `LiftStatsService` | Bests and the progress chart for a lifter; callers check access |
| `LiftAccountData` | Lifts in the data export, and deleted with the account |
| `LiftViews` | What the services take and return |
