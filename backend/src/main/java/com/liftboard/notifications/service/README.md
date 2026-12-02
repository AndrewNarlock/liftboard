# notifications/service

In-app notifications and batched pushes (docs/PLAN.md sections 5.3 and 14.7, docs/adr/0017).

| Class | Role |
| --- | --- |
| `Notifier` | What other features call, inside their transaction, to write or take back a notification |
| `NotificationService` | The caller's inbox, unread count, push switches and push devices |
| `PushDispatcher` | Groups waiting notifications into one push per person, with the 15-minute gap and the 5-a-day cap |
| `NotificationJobs` | Worker jobs: the push batch every minute, daily clean-up of old rows |
| `PushSender` | Delivers pushes; `ExpoPushSender` (Expo's free push service) or `LoggingPushSender` (logs only) |
| `PushConfig` | Picks the sender from `liftboard.notifications.push.sender` |
| `NotificationProperties` | Page size, retention, device limit and push settings (`liftboard.notifications.*`) |
| `NotificationAccountData` | Notifications and devices in the data export (never the token), and removed with the account |
