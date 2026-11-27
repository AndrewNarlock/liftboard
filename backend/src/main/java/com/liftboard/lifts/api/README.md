# lifts/api

HTTP endpoints for lifts. Every endpoint needs a signed-in user, who is always the lifter.

| Class | Role |
| --- | --- |
| `LiftController` | `POST /lifts`, `DELETE /lifts/{id}` (owner only, 404 otherwise), `GET /users/{username}/lifts` |
| `LogLiftRequest` | The lift to log; has no verification field, and unknown fields are rejected |
| `LiftResponse`, `LiftPageResponse` | A lift and a page of history; never the lifter's snapshot |
