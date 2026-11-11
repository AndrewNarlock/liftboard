# config

Application-wide configuration. Nothing here belongs to a single feature.

| Class | Role |
| --- | --- |
| `SecurityConfig` | The HTTP security rules: deny by default, the short list of public paths, hardening headers, CORS |
| `LiftboardProperties` | LiftBoard's own settings (`liftboard.*`), validated at startup |
| `OpenApiConfig` | Title, version and server entry of the generated OpenAPI document |
| `ClockConfig` | The one `Clock` the application uses, so tests can fix the time |

To make a new endpoint public, add its path to `SecurityConfig.PUBLIC_GET_PATHS` and add a test to
`SecurityConfigTest`. Everything else needs authentication.
