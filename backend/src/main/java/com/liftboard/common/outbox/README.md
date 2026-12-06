# common/outbox

The transactional outbox (docs/PLAN.md section 6.6, docs/adr/0011): a change and the event that
announces it are written in one transaction, then handlers do the follow-up work.

| File | Role |
| --- | --- |
| `OutboxWriter` | `append(type, payload)` inside the caller's transaction (it refuses to run without one) |
| `OutboxHandler` | Implemented by a feature for one event type. Must be idempotent |
| `OutboxProcessor` | Claims an event (`FOR UPDATE SKIP LOCKED`), runs its handlers and marks it done in one transaction; retries failures with back-off. Also runs each new event right after its transaction commits |
| `OutboxPollJob` | Worker only: runs whatever is still due every few seconds and deletes processed events after a week |

Event types in use:

| Event | Written by | Handled by |
| --- | --- | --- |
| `lift.changed` | `lifts` | `leaderboard` (records, passes), `progress` (writes a `progress.check`) |
| `board.improved` | `leaderboard`, when a best improves | `progress` (pass and first-place XP, board badges) |
| `lift.removed` | `lifts`, when a moderator removes a lift | `progress` (takes back what it unlocked) |
| `follow.changed` | `users` | `users` (counts), `progress` (writes a `progress.check`) |
| `post.created` | `feed` | `progress` |
| `post.engagement.changed` | `feed` | `feed` (counts), `progress` (writes a `progress.check`) |
| `progress.check` | `progress` | `progress` (re-checks one lifter in its own transaction) |
