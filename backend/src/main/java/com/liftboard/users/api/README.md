# users/api

HTTP endpoints for profiles, settings, avatars, body weight, data export and account deletion.

| Class | Role |
| --- | --- |
| `UserController` | Every `/api/v1/users` endpoint. `/users/me/...` always acts on the caller from the token |
| `MyProfileResponse` | The caller's own profile, with private fields. Only ever returned to its owner |
| `PublicProfileResponse` | What another user may see: never email, birth date, height or weight |
| `*Request, *Response` | Other request and response records |
