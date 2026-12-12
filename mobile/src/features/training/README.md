# features/training

The private workout tracker (docs/PLAN.md section 19, docs/adr/0022). It opens from the Tracker
button on your own profile; while it is open, the bottom bar shows Routines and Calendar in place of
Map and Feed (`src/components/TabBar.tsx`).

| File | Role |
| --- | --- |
| `RoutinesScreen` | The Routines tab: your routines with Start and edit, the routine limit, New routine |
| `CalendarScreen` | The Calendar tab: one month, workout days filled in, tap a day to open it |
| `RoutineEditorScreen` | Makes or changes a routine: name, exercises, a row per set; delete |
| `ExercisePicker` | The exercise list in a sheet: search, add a new exercise, delete your own |
| `WorkoutScreen` | Fills in a workout from a routine (last time's numbers), or changes a saved one |
| `WorkoutDayScreen` | One day's workouts in full, with Edit and Delete |
| `ExerciseCard` | One exercise with weight and reps inputs per set, used by the editor and the workout |
| `TrackerBackBar` | The "Profile" back button and Android back handling that leave the tracker |
| `trainingForm` | Parsing set rows, limits, messages, and day and month helpers for the calendar |
| `trainingApi`, `useTraining` | API calls and TanStack Query hooks; every change refreshes the whole tracker |
