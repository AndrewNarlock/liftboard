# src/api

How the app talks to the backend.

| File | Role |
| --- | --- |
| `schema.d.ts` | **Generated** from `docs/api/openapi.json`. Never edit it; run `npm run generate:api` |
| `client.ts` | The typed client (`api`). Adds a 10-second timeout to every request |
| `errors.ts` | `ApiFailure`, the one error type every call throws: `network`, `timeout` or `api` |

A feature wraps its calls in a small function next to its screens (see
`src/features/system/healthApi.ts`) and exposes them through a TanStack Query hook.
