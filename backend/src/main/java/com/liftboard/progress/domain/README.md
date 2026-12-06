# progress/domain

Plain rules with no database (docs/PLAN.md section 18, docs/adr/0021).

| File | Role |
| --- | --- |
| `Levels` | The level curve: XP per level, the 999 thresholds, the level for a total |
| `Achievement`, `AchievementCategory`, `BadgeTier` | Every achievement with its badge name, how to earn it, XP, section and frame |
| `AchievementRules`, `Goal` | Decides achievements from `ProgressFacts`, and how far along each one is |
| `ProgressFacts`, `FirstPlace` | What achievements are decided from, loaded in parts |
| `LiftHistory`, `LiftRecord` | Local days, personal bests, plate bests, the total, streaks and secrets from a lifter's lifts |
| `XpPlanner`, `XpEntry`, `XpSource`, `XpAmounts`, `BoardMove` | Which XP entries to add or take back, within the daily limits |
