# app/(app)/(tabs)

The tabs of the signed-in app, behind the bottom bar (`src/components/TabBar.tsx`, docs/adr/0019).
The group name does not appear in URLs, so the routes stay `/map`, `/feed`, `/notifications`,
`/profile`, `/routines` and `/calendar`.

The bar shows four tabs at a time. Normally they are Map, Feed, Inbox and You. The Tracker button on
your profile opens the workout tracker (docs/PLAN.md section 19, docs/adr/0022): while Routines or
Calendar is showing, those two take the places of Map and Feed. Going back, or tapping Inbox or You,
leaves the tracker.

| File | Tab |
| --- | --- |
| `_layout.tsx` | The tab navigator (expo-router's JS tabs) with the custom bar; the round Log button opens `/lifts/new` |
| `map.tsx` | Map |
| `feed.tsx` | Feed |
| `notifications.tsx` | Inbox |
| `profile.tsx` | You |
| `routines.tsx` | Routines (tracker) |
| `calendar.tsx` | Calendar (tracker) |

Every other signed-in screen is declared in `app/(app)/_layout.tsx` and opens above the tabs.
