# app/(app)/(tabs)

The four tabs of the signed-in app, behind the bottom bar (`src/components/TabBar.tsx`,
docs/adr/0019). The group name does not appear in URLs, so the routes stay `/map`, `/feed`,
`/notifications` and `/profile`.

| File | Tab |
| --- | --- |
| `_layout.tsx` | The tab navigator (expo-router's JS tabs) with the custom bar; the round Log button opens `/lifts/new` |
| `map.tsx` | Map |
| `feed.tsx` | Feed |
| `notifications.tsx` | Inbox |
| `profile.tsx` | You |

Every other signed-in screen is declared in `app/(app)/_layout.tsx` and opens above the tabs.
