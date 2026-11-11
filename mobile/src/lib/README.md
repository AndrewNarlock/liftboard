# src/lib

Small building blocks that are not UI and not tied to one feature.

| File | Role |
| --- | --- |
| `config.ts` | Decides which backend the app talks to (`EXPO_PUBLIC_API_URL`); release builds must use HTTPS |
| `queryClient.ts` | The TanStack Query client and the shared retry rule |

Later phases add secure token storage, date and unit helpers, and logging here.
