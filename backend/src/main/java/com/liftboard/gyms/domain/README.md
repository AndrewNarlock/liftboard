# gyms/domain

Gym entities and rules. Plain code, tested without a database (`GymRulesTest`).

| Class | Role |
| --- | --- |
| `Gym` | A gym on the map; name and address rules |
| `GymSubmission` | A missing gym or a report, waiting for a moderator |
| `BoundingBox` | A map rectangle: parsing, the antimeridian split, grid snapping for the cache |
| `GeoPoint` | A latitude and longitude |
| `GymSearchText` | Cleaned search text and its escaped `ILIKE` patterns |
| `GymSummary` | The few fields the map and lists need |
| `OsmElement`, `OsmGym`, `OsmGymRules` | The OpenStreetMap import: which elements become gyms, and their name and address |
| `GymSource`, `GymStatus`, `OsmElementType`, `SubmissionKind`, `ReportReason`, `SubmissionStatus` | Enumerations stored by name |
