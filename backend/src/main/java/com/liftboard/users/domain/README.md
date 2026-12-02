# users/domain

The user entity, the follow graph's values, and their rules. Plain code, tested without a database.

| Class | Role |
| --- | --- |
| `User` | Account and profile. `anonymize()` wipes personal fields when an account is deleted |
| `BodyWeightEntry` | One private body-weight measurement |
| `UsernamePolicy` | Format and reserved names (including `search` and `suggestions`, which are API paths) |
| `AgePolicy` | The 18+ rule |
| `Audience` | Who may see whose profile and activity: blocks, public or followers-only, follow state (docs/adr/0012) |
| `Relationship, FollowState` | How a viewer and another person are connected; friends are two accepted follows |
| `FollowChanged` | Outbox payload: recount both people's follow counts |
| `FollowCounts, Person` | Follow counts, and one person in a list |
| `UserBannedEvent` | Published when a moderator bans an account, so the auth feature revokes its sessions |
| `Division, UnitPreference, ProfileVisibility` | Enumerations stored by name |
