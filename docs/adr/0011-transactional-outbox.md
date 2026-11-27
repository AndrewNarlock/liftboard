# ADR 0011: Transactional outbox, run after commit and swept by the worker

- Status: accepted
- Date: 2026-11-27

## Context

Logging or deleting a lift has follow-up work: today, recomputing the lifter's gym record; later,
updating Redis, sending "you were passed" notifications and refreshing counts. That work must not
be lost if the process dies after the lift is saved, and must not run twice with different results.
The plan asks for a transactional outbox instead of a message broker (section 6.6).

Locally the user runs only the API, not the worker, and should still see records update.

## Decision

- `OutboxWriter.append` saves an event in the same transaction as the change; it refuses to run
  without a transaction.
- Right after that transaction commits, the API runs the event itself, in a new transaction
  (`OutboxProcessor.onAppended`). So records are up to date when the request returns, with or
  without a worker.
- The worker polls every 5 seconds for anything still due (a crash, or a failed handler waiting for
  its retry) and deletes processed events after 7 days.
- An event is claimed with `FOR UPDATE SKIP LOCKED`, its handlers run, and it is marked processed,
  all in one transaction. Failures retry with exponential back-off (10 s doubling to 1 hour) and are
  marked failed after 10 attempts.
- A process claims only event types it has a handler for, so an older process never fails an event
  that a newer one knows.
- Handlers must be idempotent. The first one, `lift.changed`, names a slice (lifter, gym, lift,
  tier) rather than a lift, and recomputes that slice's best from `lifts` under an advisory lock, so
  repeats and out-of-order runs give the same answer.

## Alternatives considered

- **Update `gym_records` in the logging transaction.** Simplest, but every later side effect
  (notifications, Redis) would need the outbox anyway; one path for all of them is easier to reason about.
- **Worker only.** Records would lag by the poll interval, and nothing would update locally
  without the worker running.
- **A message broker.** Another service to run and secure, for a few events a second.

## Consequences

- Logging a lift does one extra short transaction after commit (well under the 300 ms target).
- If the after-commit run fails, records lag until the worker's next poll; boards are unaffected,
  because they read `lifts` directly (ADR 0010).
- Failed events stay in `outbox_events` with their error, for a person to look at. A view of them
  belongs on the admin page (Phase 5).
