# training/domain

Plain rules and records with no database (docs/PLAN.md section 19, docs/adr/0022).

| File | Role |
| --- | --- |
| `TrainingRules` | Sizes and ranges, the routine limit, the allowed days, and filling a workout from the last one |
| `SetEntry` | One set: weight in kilograms and reps |
| `PlannedExercise` | An exercise id and its sets as the app sent them |
| `NamedExercise` | An exercise with its name and sets, as routines, drafts and workouts show it |
| `Exercise` | An exercise in the user's list, built-in or their own |
| `Routine`, `RoutineSummary` | A routine in full, and as the routines list shows it |
| `Workout`, `WorkoutDraft`, `CalendarEntry` | A saved workout, one ready to fill in, and one on the month calendar |
