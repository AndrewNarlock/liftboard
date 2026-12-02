# lifts/domain

| File | Role |
| --- | --- |
| `Lift` | A logged lift, with the lifter's snapshot (age, body weight, division) at the time |
| `LifterSnapshot` | That snapshot; private, never shown to others |
| `LiftType` | Squat, bench, deadlift, overhead press, each with a weight ceiling |
| `VerificationStatus` | Unverified or Verified board; set by server code only |
| `Strength` | Estimated one-rep max (Epley) and "weight needed to beat" as pure functions |
| `LiftChanged` | Outbox payload: one lifter's lifts for one gym, lift and tier changed |
| `LiftSummary`, `LiftBest`, `ProgressPoint` | Read models for history and stats; none holds snapshot values |
| `LiftCursor` | Keyset cursor for lift history |
| `ModeratedLift` | A lift as a moderator sees it, without the lifter's private snapshot |
