# users/service

Profile, account and follow-graph use cases.

| Class | Role |
| --- | --- |
| `UserAccounts` | Account lookups and creation, used by the auth feature |
| `ProfileService` | Read and edit profiles, avatars and body weight; decides who may see whose profile and activity |
| `FollowService` | Follow, unfollow, accept or decline requests, remove followers; daily limits and the 30-day decline rule |
| `BlockService` | Block and unblock; a block removes follows both ways |
| `PeopleService` | Followers, following, friends, requests and blocked lists (keyset pages), and people search |
| `RelationshipService` | Read-only follow and block answers for other features (feed, leaderboard) |
| `SocialCountsHandler` | Runs `follow.changed` outbox events: recounts both people from `follows` |
| `SocialRepairJob` | Worker job: nightly recount of drifted counts, and forgets declines older than 30 days |
| `SocialAccountData` | The follow graph in the data export, and removed with the account |
| `SocialProperties` | Follow limits (`liftboard.social.*`) |
| `AccountDeletionService` | Deletes an account in one transaction and signs out every device |
| `DataExportService` | "Download my data"; features add sections through `common.account.PersonalDataContributor` |
| `AccountModeration` | Ban, unban and clear a profile, for the moderation feature (Phase 5) |
| `AccountPurgeJob` | Worker job: permanently removes accounts deleted more than 30 days ago |
| `ProfileViews, UserAccount, NewAccount` | Read models and inputs passed to and from the services |
