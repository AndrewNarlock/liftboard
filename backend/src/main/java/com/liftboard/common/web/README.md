# common/web

Request-level helpers that keep servlet and security types out of services.

| Class | Role |
| --- | --- |
| `RequestId, RequestIdFilter` | A request id on every request, in logs and the `X-Request-Id` header |
| `AuthenticatedUser` | The signed-in caller, from the verified access token. Add it as a controller parameter |
| `ClientInfo` | The caller's IP address and user agent, for rate limits and the audit log |
| `StaffTokens` | What marks a staff token (scope `admin`, role claim), shared by the code that issues tokens and `SecurityConfig` |
