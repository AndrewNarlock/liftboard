# progress/service

Levels, XP and achievements (docs/PLAN.md section 18, docs/adr/0021).

| Class | Role |
| --- | --- |
| `ProgressEngine` | Brings one lifter up to date: locks their row, reconciles lift XP, pays board XP, syncs first places, decides new achievements, adds up the level. Every handler and job ends here |
| `ProgressHandlers` | Outbox handlers. Shared events (`lift.changed`, `follow.changed`, `post.engagement.changed`) only write a `progress.check`; `board.improved`, `lift.removed` and `post.created` run the engine |
| `ProgressService` | My level and new unlocks, anyone's achievements page (following profile privacy), the showcase, the time zone |
| `ProgressJobs` | Worker only: the quiet backfill for accounts from before this feature or a rules change, and the daily King of the Hill check |
| `ProgressAccountData` | Deletes progress with the account and adds it to the data export |
| `ProgressProperties` | `liftboard.progress.*`: XP amounts and daily limits, the Premium switch, the launch date, the King of the Hill period |
