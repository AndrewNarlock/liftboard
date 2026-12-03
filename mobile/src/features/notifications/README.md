# features/notifications

The notification list, push switches and push registration (docs/PLAN.md sections 5.3 and 14.7,
docs/adr/0017).

| File | Role |
| --- | --- |
| `NotificationsScreen.tsx` | The Inbox tab: newest first, pull to refresh; opening it marks everything read; tapping one opens what it is about |
| `NotificationSettingsScreen.tsx` | One push switch per type |
| `notificationText.ts` | The sentence for each type, where tapping leads, and the switch labels |
| `notificationsApi.ts` | Calls to the notification endpoints |
| `useNotifications.ts` | TanStack Query hooks, including the unread count on the Inbox tab |
| `pushRegistration.ts` | Asks permission, registers the Expo push token when signed in, removes it on sign-out |

Pushes need a development build with the `expo-notifications` plugin and, on Android, Firebase
credentials in EAS (see mobile/README.md). Without them the list still works.
