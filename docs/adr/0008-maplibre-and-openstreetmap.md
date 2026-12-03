# ADR 0008: MapLibre with OpenFreeMap tiles, gyms from OpenStreetMap

- Status: accepted; the default map style changed in ADR 0019
- Date: 2026-11-25

## Context

Phase 2 adds the gym map. The plan names Mapbox (`@rnmapbox/maps`) and allows swapping it for
MapLibre behind one map component (docs/PLAN.md sections 2 and 12). Mapbox's mobile SDK is billed
per monthly active user above a free allowance and needs a card on file. The project prefers free
options. The app runs on Expo SDK 58, which uses only React Native's New Architecture.

Gyms need a source. The plan says to seed them from OpenStreetMap (OSM) with a re-runnable import.

## Decision

- **Map SDK:** `@maplibre/maplibre-react-native` 11 (open source, BSD-2; version 11 supports only
  the New Architecture, which is what Expo SDK 58 needs). All map code is in one component,
  `mobile/src/features/gyms/GymMap.tsx`, so the SDK can be swapped.
- **Map tiles and style:** OpenFreeMap's "liberty" style (`https://tiles.openfreemap.org/styles/liberty`):
  free, no account, no API key, no usage limit. The URL is one setting,
  `EXPO_PUBLIC_MAP_STYLE_URL`, so the provider can change without a code change.
- **Clustering** happens on the phone (a clustered GeoJSON source), as section 6.1 asks.
- **Gym data:** the Overpass API returns OSM elements tagged as fitness centres, gyms, or sports
  centres with a lifting sport, inside a named box. `OsmGymRules` drops private gyms and places
  where nobody lifts (yoga, pilates, gymnastics, dance and similar, by sport tag or name). Rows
  are keyed by OSM type and id, so a re-import updates instead of duplicating, and a place the
  rules now reject is hidden rather than deleted. Gyms missing from a download are left alone,
  because a partial download must never close real gyms.
- **Attribution:** the map shows its attribution control (© OpenStreetMap contributors and
  OpenFreeMap), and gym pages from OSM say "Gym data © OpenStreetMap contributors".

## Alternatives considered

- Mapbox: polished, but per-user billing and a card on file, for no feature this phase needs.
- `react-native-maps` (Google or Apple maps): Google Maps on Android needs an API key with
  billing, and clustering is not built in.
- Hosting our own tiles from day one (Protomaps PMTiles on R2): free at small scale and fully under
  our control, but more setup than this phase needs. It stays the fallback if OpenFreeMap changes.

## Consequences

- No map bill and no account. In exchange, OpenFreeMap is a donation-funded service with no
  guarantee. If it changes its terms or goes down, change `EXPO_PUBLIC_MAP_STYLE_URL` (to
  self-hosted tiles on R2, or a paid provider).
- The map needs native code, so the app no longer runs in Expo Go. Development uses a development
  build made with EAS (free plan), see mobile/README.md.
- **Open risk, legal:** OSM data is under the ODbL. Showing it in the app needs attribution, which
  is done. A database that mixes OSM gyms with our own data may count as a derivative database,
  whose OSM part must then be offered under the ODbL if it is used publicly. This goes to the legal
  review listed in docs/PLAN.md section 11 before launch.
- Some gym tagging in OSM is wrong or missing. Users fix this through reports and suggestions,
  which a moderator reviews (queue in Phase 5).
