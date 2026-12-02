# ADR 0015: Reports, moderator actions and a basic text filter

- Status: accepted
- Date: 2026-11-30

## Context

Phase 5 needs what the App Store asks of apps with user content (docs/PLAN.md sections 5.6 and 9):
a report button on every post, comment, profile and lift; a moderator who can hide content, remove
fake lifts and ban accounts; every action in the audit log; and basic filtering of slurs and spam. The
user is the only moderator, so the design must cope with days when nobody checks the queue, and
mistakes must be reversible.

The user decided four things at the start of the phase (2026-11-30):

1. The filter blocks slurs and spam only. Ordinary swearing is allowed.
2. A post or comment reported by three different people is hidden until a moderator looks. The
   moderator's decision is final.
3. A ban hides the person's profile, posts, comments and board rows while it lasts. Nothing is
   deleted, so lifting the ban restores everything.
4. Pushes are capped at five a day (ADR 0017).

## Decision

**Reports.** One table, `reports`, for all four target types, one row per reporter and target (a
unique constraint; reporting again is a no-op that gets the same `202`). A post, comment or lift can
be reported only by someone who can see it (others get `404`); a profile by anyone who knows the
username, even across a block, so someone who blocked a harasser can still report them. Lifts can be
reported across a block too, because boards still show blocked lifters' rows (ADR 0012). Reports are
the reporter's personal data: exported, and deleted with their account. Reports *about* someone stay
until that account is purged. At most 30 reports a day per account.

**Automatic hiding.** When three different people have open reports on a post or comment, it is
hidden (`hidden_reason = REPORTS`) and the event is audited with no actor. Profiles and lifts never
hide automatically: hiding a person or taking a lift off a board waits for a person. If a moderator
dismissed reports on a target before, reports can no longer hide it.

**Hidden, not deleted.** Posts and comments get `hidden_at` and `hidden_reason` (`REPORTS` or
`MODERATOR`). Every read filters them out for everyone, the author included, inside the same SQL that
pages, so pages never come back short. A hidden comment stops counting in its post's comment count.
A moderator can restore either.

**Bans** are `users.banned_at` plus a moderator note. Every query that already hid deleted accounts
now also hides banned ones (profiles, lists, search, feed, comments, boards, records, suggestions,
notifications). The person's sessions end at once (ADR 0016), their next sign-in answers
`ACCOUNT_SUSPENDED` (only after the right password, so it reveals nothing to anyone else), and they
get an email. Unbanning clears the column; nothing else needs restoring.

**Fake lifts are deleted**, as section 13.10 says. The lift leaves every board at once, its record
post goes with it, the `lift.changed` event recomputes the lifter's best, and the audit entry keeps
what the lift was (gym, lift, weight, reps), since the row is gone. Lifts logged more than 300 m from
their gym (the Phase 3 `far_from_gym` flag) wait in a "flagged lifts" queue until a moderator keeps
or removes them; keeping sets `lifts.reviewed_at`.

**Moderator actions** live in the `moderation` feature, which calls the owning feature for the
change (`FeedModeration`, `LiftModeration`, `AccountModeration`, `GymSubmissionReview`) and writes
the audit entry in the same transaction, so an action and its record commit together. Acting on a
target resolves its open reports: hide, remove, ban and clear mark them `ACTIONED`; restore, keep and
dismiss mark them `DISMISSED`. Whoever's content was removed gets a `CONTENT_REMOVED` notification,
which cannot be switched off. Gym suggestions and reports from Phase 2 are decided here too:
approving a missing gym adds it to the map; approving a "closed", "not a gym" or "duplicate" report
closes the gym; "wrong location" or "wrong details" are only marked done, because the next
OpenStreetMap import would overwrite a local edit (fix them in OpenStreetMap instead).

**The text filter** is `common.text.ContentFilter` with a bundled list of slurs
(`moderation/blocked-terms.txt`). It lives in `common` so posts, comments, usernames, display names,
bios and lift notes can all use it without dependency cycles. Terms match as whole words after
lowercasing, removing accents and undoing look-alike characters (`0` for `o`, `@` for `a`); letters may
repeat and words spelled out letter by letter are joined. Whole-word matching avoids blocking innocent
words that contain a term; a few unambiguous terms marked `!` are also searched for inside usernames.
Spam is more than two links in a post or comment (one in a bio or note, none in a display name), a
run of 25 identical characters, the same post text twice in a day, or the same comment four times in
an hour. A refusal is `VALIDATION_FAILED` on the field, with a plain message.

## Alternatives considered

- **Delete reported content instead of hiding it.** Simpler reads, but a wrong decision could not
  be undone, and the evidence would be gone. Rejected.
- **Hide content after reports from anyone (one report).** One angry person could take down any
  post. Three different people, with the moderator's word final, matches section 13.6 for videos.
- **A paid moderation API** (OpenAI, Perspective, Hive) for the text filter. Better recall, but it
  costs money or sends user text to a third party. Out of scope for "basic filtering"; reports cover
  what the list misses.
- **Profanity list (for example LDNOOBW).** The user chose to allow swearing, and broad lists block
  many innocent words.
- **Ban by deleting or anonymizing.** Irreversible. Rejected per the user's decision.

## Consequences

- Every new read of user content must filter `banned_at` and `hidden_at`. The pattern is the same as
  `deleted_at`; reviewers should check for it. Tests (`BanIT`, `ModerationIT`) cover each surface.
- The term list needs care: adding a word that appears inside common words blocks real posts. The
  list's header and `ContentFilterTest` say how to add one safely.
- A banned person's follower counts still include them (counts are not recomputed on ban); they are
  hidden in every list, so the counts can be one or two higher than the lists. Acceptable.
- Reports from accounts that are often wrong count the same as any other (section 13.6 suggests
  weighting them). Revisit if abuse appears.
