# users/domain

The user entity and its rules. Plain code, tested without a database.

| Class | Role |
| --- | --- |
| `User` | Account and profile. `anonymize()` wipes personal fields when an account is deleted |
| `BodyWeightEntry` | One private body-weight measurement |
| `UsernamePolicy` | Format and reserved names |
| `AgePolicy` | The 18+ rule |
| `AccountDeletedEvent` | Published when an account is deleted, so other features remove their data |
| `Division, UnitPreference, ProfileVisibility` | Enumerations stored by name |
