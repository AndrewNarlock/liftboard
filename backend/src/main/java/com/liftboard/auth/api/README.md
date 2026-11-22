# auth/api

HTTP endpoints for sign-up, sign-in and sessions, and their request and response records.

| Class | Role |
| --- | --- |
| `AuthController` | Every `/api/v1/auth` endpoint. Public except logout-everywhere; all rate limited |
| `*Request` | Request bodies, validated with Bean Validation. `toString()` never prints passwords or tokens |
| `SessionResponse` | The access and refresh token pair returned after any sign-in |
| `SocialSignInResponse` | Either a session or "profile required" for a first-time Apple or Google user |
