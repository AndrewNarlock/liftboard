# features/gyms

The gym map, search, gym pages, and suggestions and reports.

| File | Role |
| --- | --- |
| `GymMap.tsx` | The map. The only file that uses MapLibre (docs/adr/0008), so the library can be swapped |
| `MapScreen.tsx` | The home screen: map, search bar, selected-gym panel with record holders, "Log a lift", location fallback |
| `GymSearchScreen.tsx` | Search by name or address, nearest first when location is already allowed |
| `GymDetailScreen.tsx` | One gym: record holders, its leaderboard (from `features/leaderboard`), "Log a lift here" |
| `ReportGymScreen.tsx`, `SuggestGymScreen.tsx` | Send a report or a missing gym to the moderators |
| `gymsApi.ts` | Calls to `/api/v1/gyms/...`, including nearby gyms for the lift form |
| `useGyms.ts` | Queries and mutations for the screens |
| `mapArea.ts` | Map bounds to the `bbox` parameter; gyms to GeoJSON |
| `location.ts` | "While using the app" permission and a rough position |
| `GymChooser.tsx` | Pick the gym for a lift or a post: the route's gym, else the nearest, with "Change" to search |
| `routeParams.ts`, `useDebouncedValue.ts` | Small helpers |

Tests replace `GymMap` and MapLibre with stand-ins, because native maps cannot run in Jest.
