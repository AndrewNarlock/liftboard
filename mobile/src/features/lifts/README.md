# features/lifts

Logging lifts and lift history (docs/PLAN.md section 5.4).

| File | Role |
| --- | --- |
| `liftsApi.ts` | Calls to `POST /lifts`, `DELETE /lifts/{id}`, `GET /users/{username}/lifts` |
| `useLifts.ts` | Log (and read the new rank), delete, history; refreshes boards, records and stats afterwards |
| `liftForm.ts` | Form rules that mirror the server: weight ceilings, 1 to 10 reps, body weight under 30 days old |
| `LogLiftScreen.tsx` | The form: nearest gym picked for you, lift, weight, reps, body weight, note; then the result, rank, and "Post it" (a record post for everyone or followers only, only if tapped). The gym picker is `features/gyms/GymChooser.tsx` |
| `LiftHistory.tsx` | Recent lifts on a profile; the owner can delete one after confirming |

The phone's position goes with a logged lift only so the server can flag lifts far from the gym;
the server never stores it.
