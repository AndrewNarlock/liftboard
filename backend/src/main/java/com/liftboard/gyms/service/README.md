# gyms/service

Use cases for gyms.

| Class | Role |
| --- | --- |
| `GymMapService` | The map area (through the cache), search, nearby, one gym |
| `GymAreaCache` | Recent map answers in memory for 5 minutes (docs/adr/0009) |
| `GymSubmissionService` | Suggestions and reports, 10 a day per user |
| `GymAccountData` | Exports a user's submissions and deletes them with the account |
| `OsmGymImporter` | Saves downloaded OSM elements as gyms; safe to re-run |
| `GymImportRunner` | The `gym-import` profile: import one area or file, then exit |
| `OverpassClient`, `OverpassQuery`, `OverpassResponseParser` | Download and read OpenStreetMap data |
| `GymProperties` | Settings under `liftboard.gyms.*` |
| `GymViews` | What the services return |
| `GymSubmissionReview` | Moderators decide suggestions and reports: add a gym, close one, or mark done (docs/adr/0015) |
