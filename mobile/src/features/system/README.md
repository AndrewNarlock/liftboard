# features/system

The server status screen, the first screen of the app in Phase 0. It proves the whole chain works:
phone, typed API client, backend, database.

| File | Role |
| --- | --- |
| `healthApi.ts` | Calls `GET /api/v1/health` and turns any failure into an `ApiFailure` |
| `useHealth.ts` | The TanStack Query hook around it |
| `SystemStatusScreen.tsx` | The screen: loading, connected, and each kind of failure, with retry |

It will stop being the first screen once sign-in exists (Phase 1). Keep it reachable from
settings as a diagnostics page.
