# ADR 0020: Boards rank by the weight lifted; big three only; the open board is everyone

- Status: accepted (changes the ranking metric and open division of ADR 0010)
- Date: 2026-12-03

## Context

On a phone test of the redesign, the owner saw boards headline the estimated one-rep max (336 lb)
instead of the weight on the bar (315 × 2). That read as the app saving the wrong number. The
"Beat this" card said "1st in your bracket" while the board under it, with the "All lifters"
filter, showed someone ahead, because the card always used the lifter's own bracket. The owner
also wanted the open division to mean everyone, a one-tap "my bracket" filter, no overhead press,
and a more eye-catching first place.

## Decision

- Boards, records, personal bests, "you were passed" notifications and record-post ranks all use
  one order: **heaviest weight, then most reps, then the earlier lift, then the lower user id.** The
  total is the sum of the heaviest squat, bench and deadlift. The estimate stays on each lift and is
  shown in small type for sets of more than one rep. `gym_records` stores `best_weight_kg` and
  `best_reps`; the `lifts_board` index is on `weight_kg DESC, reps DESC`; cursors carry the reps
  (version `b2`).
- **Only squat, bench press and deadlift** are lifts. Migration V9 deletes overhead press logs
  (with their record posts, records, notifications and outbox events) and tightens the checks.
- **`division=OPEN` (or none) is everyone.** `MEN` and `WOMEN` still narrow the board. A weight
  class without a division is an open class, applied to every lifter's body weight.
- **`myBracket=true`** replaces division, age group and weight class with the caller's own, worked
  out on the server from their profile and latest body weight.
- **"Beat this" takes the same filters as the board** and returns the bracket it used. Its targets
  are the leader's weight plus 0.5 kg for a single, and the leader's weight for one more rep (up to
  10 reps).
- The app shows first place on a "champion" card with a shimmer built from React Native's own
  `Animated` (no new package), which stays still when the phone asks for reduced motion.

## Alternatives considered

- **Keep ranking by the estimate, but headline the weight:** a small change, but rows would look
  out of order (315 lb above 320 lb), which is worse than the original confusion.
- **Heaviest single only:** simple, but a heavy triple would not count at all; ranking by weight
  with reps as the tie-break keeps every set on the board.
- **Compute "my bracket" in the app:** the app knows its own profile, but the server already owns
  the bracket rules (age today, class at the latest body weight), so it stays there and both the
  board and the card use the same answer.
- **Keep overhead press logs as hidden history:** extra rules for a lift nobody can see; only test
  accounts exist, so they are deleted.

## Consequences

- What is shown and what is ranked are the same number, and the card always matches the board.
- A heaviest-weight board pushes toward heavy sets more than an estimate did; keep the "not
  training advice" disclaimer and consider a safety tip for large jumps (plan section 17).
- The API changed: `HeldRecord` and progress points carry weights, board rows gain `e1rmKg`, the
  `Bracket` schema gains `mine`, and `OHP` is gone from every enum. App types were regenerated.
- Revisit the open classes if many women use the open board: the men's limits start at 59 kg, so
  lighter lifters all share the lowest open class.
