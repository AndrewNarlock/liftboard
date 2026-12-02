# ADR 0017: In-app notifications, and pushes through Expo, batched and capped at five a day

- Status: accepted
- Date: 2026-11-30

## Context

Sections 5.3 and 14.7 of the plan ask for notifications when someone likes, comments, follows, asks
to follow, accepts a request, or passes you on a gym board, each with a per-type off switch, batched
so nobody gets more than "a few a day". The user chose a cap of five pushes a day (2026-11-30). Push
must be free. The app is an Expo development build on Android; iOS comes at the end of the project.

## Decision

**Every notification is a row** in `notifications` (recipient, type, actor, and the post, comment,
gym or lift it is about), written by the `Notifier` inside the transaction that made the change, so
the two commit together. That row is the in-app list. Actions that are taken back delete their row
(unlike, unfollow, a withdrawn, accepted or declined request). A `dedup_key` makes writes idempotent
where an event could be written twice. The inbox query leaves out notifications whose actor has since
been blocked (either way), banned or deleted, in the same SQL that pages. Rows are kept 90 days.

**Passed on a board** is found in the leaderboard's `lift.changed` handler: it reads the lifter's
best on the gym's all-time board before and after the refresh, and if it improved, lists the visible
lifters it now ranks above that it did not before (at most 10, nearest the top first; nobody in a
block, nobody hidden from boards, and nothing at all if the lifter is hidden from boards). Comparing
before and after makes a repeated event find no change, so it never notifies twice; the dedup key
(recipient and lift) backs that up.

**Pushes are a separate, batched step.** A job in the worker runs every minute. For each person with
waiting notifications at least a minute old (so a burst of likes groups), in one transaction with the
rows locked:

1. types they switched off, and actors they can no longer see, are marked `SKIPPED` (still listed);
2. no devices: `SKIPPED`;
3. last push less than 15 minutes ago: wait, so what arrives in between goes out together;
4. already five pushes in 24 hours: `SKIPPED`;
5. otherwise one push for everything waiting, such as "Sam and 3 others liked your post", and the
   rows are marked `SENT`.

The push is sent after commit. Delivery is at most once: if sending fails it is logged and dropped,
because the notification is in the list anyway.

**Expo's push service** delivers to FCM (Android) and APNs (iOS). It is free, needs no server key (an
optional access token is supported), and the app gets its token from `expo-notifications`. Tokens
Expo reports as `DeviceNotRegistered` are deleted. The app registers its token when signed in and
removes it before signing out. A device keeps at most five tokens per account, and a token registered
by another account moves to it (a shared phone).

**Moderation notices** (`CONTENT_REMOVED`) cannot be switched off and have no actor.

Locally there is one process, so the API runs the worker's jobs too (`liftboard.worker.enabled=true`
in the `local` profile); in production only the worker does.

## Alternatives considered

- **Send a push as each event happens.** Simple, but a popular post would buzz someone dozens of
  times. Batching is what makes the cap possible without losing the information.
- **Firebase Cloud Messaging and APNs directly.** Free, but two integrations, two sets of credentials
  on the server, and more code to secure. Expo's service wraps both; the app is already on Expo.
- **A paid service** (OneSignal, Pusher Beams). Not needed at this size.
- **Notifications through the outbox.** Each like would write an event whose handler writes the
  row. Writing the row directly in the same transaction gives the same guarantee with less moving
  machinery; the push step is the part that needs to be asynchronous.

## Consequences

- Android pushes need the project's Firebase (FCM v1) credentials uploaded to EAS once, and a new
  development build with the `expo-notifications` plugin (mobile/README.md). Without them the app
  works and the in-app list works; only pushes are missing.
- Expo's delivery receipts are not checked yet: errors that only show in receipts (a token revoked
  later) are not acted on. Tokens still go away when Expo reports them in the send response, and a
  device keeps at most five. Revisit if many pushes go to dead tokens.
- Lock-screen text can show part of a comment. That is normal for social apps; the per-type switch
  turns it off.
- Push text is written by the server in English; the in-app list is written by the app, so it can be
  translated later.
