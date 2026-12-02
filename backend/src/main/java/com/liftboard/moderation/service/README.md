# moderation/service

Reports and moderator actions (docs/PLAN.md section 5.6, docs/adr/0015). The changes themselves
are made by the owning features (`FeedModeration`, `LiftModeration`, `AccountModeration`,
`GymSubmissionReview`); this package decides, resolves reports and writes the audit log.

| Class | Role |
| --- | --- |
| `ReportService` | Users report a post, comment, profile or lift; hides a post or comment after 3 reporters |
| `ModerationService` | Every moderator action, each audited in the same transaction |
| `ModerationQueue` | What the admin page reads: overview, queue, one case, flagged lifts, gym submissions, accounts, audit log |
| `ModerationAccountData` | A user's own reports in the data export, and removed with the account |
