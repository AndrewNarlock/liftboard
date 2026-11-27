# tools

Scripts that support development but are not part of the app or the backend.

| Folder | What it does |
| --- | --- |
| `api-client/` | Generates `mobile/src/api/schema.d.ts` from `docs/api/openapi.json`. Run it with `npm run generate:api` in `mobile/`. It has its own `package.json` because the generator needs TypeScript 5 while the app uses TypeScript 6 (see ADR 0003) |

| `gym-import/` | How to import gyms from OpenStreetMap (the code is in the backend) |
| `loadtest/` | k6 load tests; `map.js` and `leaderboard.js` check the latency targets |
| `seed/` | Seed data (500 gyms, 100,000 lifters, 1,000,000 lifts) for checks and load tests, and its removal. Never for production |
