# ADR 0018: Lift videos for Premium only; no photo posts; profile pictures off until after launch

- Status: accepted
- Date: 2026-12-02

## Context

The app's owner is its only moderator and cannot look at every upload. Today post photos and
profile pictures are re-encoded and stripped of metadata (ADR 0007), but they go public as soon as
they are uploaded. Nothing checks what they show. No automated filter catches everything. Scanning
images safely before launch would need a hash-matching service for known child abuse material, such
as Microsoft PhotoDNA, which is free but needs an application whose approval time is outside our
control. The owner wants the only paid feature to be video uploads.

## Decision

- **Lift videos are the only upload, and only for paying users.** `verification.policy` has two
  modes: `TESTERS_ONLY` (accounts a moderator marks, Phase 7) and `PAID_ONLY` (Premium, Phase 8).
  `FREE_BETA` and `FREE_ALLOWANCE` are dropped. Paying never skips the checks in docs/PLAN.md
  section 13. Until a hash-matching service is in place, no video is auto-approved.
- **Photo posts are removed** at the start of Phase 6. Posts are text, plus the record posts made
  from lifts.
- **Profile pictures are switched off** at the start of Phase 6 by a server setting. Everyone shows
  the default picture. The Phase 1 avatar code stays, and pictures come back after launch with the
  scanning described in docs/PLAN.md section 16.3.
- Premium (lift video uploads) is the only thing people pay for. There are no creator
  subscriptions.

Stored files are deleted through a small queue table, `media_deletions`: the migration that drops
the photo column and clears the avatars queues their files, and the worker's media clean-up job
deletes them from storage (SQL cannot reach R2 or the disk). Later removals can use the same queue.

Full rules and tests: docs/PLAN.md section 16.

## Alternatives considered

- **Keep photo posts and profile pictures, and scan them before launch:** the scanner and the
  hash-matching approval would have to be ready by Phase 6, which could delay the release. It is
  also more review work for the one moderator.
- **Profile pictures without scanning:** the most visible image in the app, open to every free
  account, with nothing checking it. Not acceptable.
- **A free video beta for everyone (the original section 15.7):** fills the Verified boards sooner,
  but means reviewing videos from anyone before there is any revenue.
- **Creator subscriptions** (people subscribe to other lifters, with a revenue share): considered and
  dropped. They need payouts, identity checks and tax handling, and subscriber-only content is the
  hardest kind to moderate.

## Consequences

- The app launches in Phase 6 with no user-uploaded images or videos. There is nothing visual to
  moderate at launch, and the legal duties for abuse material start with videos in Phase 7.
- Profiles look plainer at launch: everyone has the default picture.
- Phase 6 starts with a small removal job instead of new upload features.
- The Verified boards fill more slowly, because only testers, then subscribers, can verify.
- Revisit profile pictures after launch, once the scanning service from Phase 7 exists. Write an ADR
  then.
