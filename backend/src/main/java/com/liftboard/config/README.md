# config

Application-wide configuration. Feature settings live with their feature (`AuthProperties`,
`MediaProperties`).

| Class | Role |
| --- | --- |
| `SecurityConfig` | The HTTP security rules: deny by default, the short lists of public paths, access-token checking, hardening headers, CORS |
| `LiftboardProperties` | Application-wide settings (`liftboard.cors`, `liftboard.secrets`, `liftboard.email`), validated at startup |
| `SecretKeysConfig` | Loads the token-signing and HMAC keys; required in production, random in development |
| `EmailConfig` | Picks the email sender; production refuses logged emails |
| `ExecutorConfig` | The background thread pool that sends email |
| `SchedulingConfig` | Turns on scheduled jobs in the worker only |
| `WebConfig` | Lets controllers take `AuthenticatedUser` and `ClientInfo` parameters |
| `OpenApiConfig` | Title, version, server and bearer scheme of the generated OpenAPI document |
| `ClockConfig` | The one `Clock` the application uses, so tests can fix the time |

To make a new endpoint public, add its path to `SecurityConfig.PUBLIC_GET_PATHS` or
`PUBLIC_POST_PATHS`, give it a rate limit, and add a test. Everything else needs an access token.
