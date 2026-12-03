# features/gyms

The gym map, search, gym pages, and suggestions and reports.

| File | Role |
| --- | --- |
| `GymMap.tsx` | The map. The only file that uses MapLibre (docs/adr/0008), so the library can be swapped. Its style follows the light or dark theme, and the selected gym gets a large medallion |
| `MapScreen.tsx` | The Map tab: map, floating search bar, locate button, "Missing a gym?", and the panel for a tapped gym (record holders, "Open board", "Log a lift") that closes with a drag down |
| `GymSearchScreen.tsx` | Search by name or address, nearest first when location is already allowed |
| `GymDetailScreen.tsx` | One gym: its leaderboard (from `features/leaderboard`) with "Log a lift here"; posting about the gym and reporting a problem are in the More menu |
| `ReportGymScreen.tsx`, `SuggestGymScreen.tsx` | Send a report or a missing gym to the moderators |
| `gymsApi.ts` | Calls to `/api/v1/gyms/...`, including nearby gyms for the lift form |
| `useGyms.ts` | Queries and mutations for the screens |
| `mapArea.ts` | Map bounds to the `bbox` parameter; gyms to GeoJSON |
| `location.ts` | "While using the app" permission and a rough position |
| `GymChooser.tsx` | Pick the gym for a lift or a post: the route's gym, else the nearest, with "Change" to search |
| `routeParams.ts`, `useDebouncedValue.ts` | Small helpers |

Tests replace `GymMap` and MapLibre with stand-ins, because native maps cannot run in Jest.
