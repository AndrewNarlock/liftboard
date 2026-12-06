# notifications/domain

Notification types and the push batching text (docs/adr/0017). Plain code, no database.

| Class | Role |
| --- | --- |
| `NotificationType` | What a notification is about; moderation notices cannot be switched off. `ACHIEVEMENT` carries the badge's key and name (docs/adr/0021) |
| `NewNotification` | A notification to write, built per type with its de-duplication key |
| `ContentKind` | What a moderator removed |
| `PushPlatform` | Android or iOS |
| `PushMessages` | Turns a person's waiting notifications into one push ("Sam and 3 others liked your post") |
