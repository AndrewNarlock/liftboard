# users/service

Profile and account use cases.

| Class | Role |
| --- | --- |
| `UserAccounts` | Account lookups and creation, used by the auth feature |
| `ProfileService` | Read and edit profiles, avatars and body weight |
| `AccountDeletionService` | Deletes an account in one transaction and signs out every device |
| `DataExportService` | "Download my data"; features add sections through `PersonalDataContributor` |
| `AccountPurgeJob` | Worker job: permanently removes accounts deleted more than 30 days ago |
| `ProfileViews, UserAccount, NewAccount` | Read models and inputs passed to and from the services |
