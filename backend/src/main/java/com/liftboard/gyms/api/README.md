# gyms/api

HTTP endpoints for gyms. Every endpoint needs a signed-in user.

| Class | Role |
| --- | --- |
| `GymController` | `GET /gyms?bbox=` (map), `/gyms/search`, `/gyms/nearby`, `/gyms/{id}`; `POST /gyms/suggestions`, `/gyms/{id}/reports` |
| `GymMapResponse`, `GymListResponse`, `GymSummaryResponse` | Gyms on the map or in a list |
| `GymResponse` | One gym |
| `SuggestGymRequest`, `ReportGymRequest`, `GymSubmissionResponse` | Suggestions and reports for moderators |
