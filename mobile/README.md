# mobile

The LiftBoard app for iOS and Android: Expo SDK 58, React Native, TypeScript, Expo Router,
TanStack Query.

## Run it

```bash
npm install
npm start
```

Then open it one of these ways:

- **Your own phone (simplest):** install Expo Go, scan the QR code. The phone must reach the
  backend, so start the backend with `LIFTBOARD_API_BIND=0.0.0.0` (see `infra/README.md`) and set
  `EXPO_PUBLIC_API_URL=http://<this computer's Wi-Fi address>:8080` in `mobile/.env`.
- **Android emulator:** press `a`. It reaches the backend on this computer with no configuration.
- **iOS simulator:** needs a Mac. On Windows, use a real iPhone with Expo Go.

From Phase 2 the map needs native code that Expo Go does not include, so the app will need a
development build instead.

## Trying sign-up in development

1. Start the backend as above. With no mail server configured it writes every email to its log.
2. In the app, tap **Create an account** and fill in the form.
3. Find the line `DEVELOPMENT EMAIL (not sent)` in the backend's log. The 6-digit code is in it.
   Type it into the app and you are signed in.

Password reset works the same way. Profile pictures are stored on this computer, in
`~/.liftboard/media`.

**Sign in with Apple** works in Expo Go on an iPhone, but Expo Go signs in as Expo's own app, so the
backend must accept that audience: start it with
`LIFTBOARD_APPLE_AUDIENCES=com.liftboard.app,host.exp.Exponent`. In a real build only
`com.liftboard.app` is needed. **Google sign-in** is not in the app yet: it needs Google OAuth
client ids and a development build (it cannot run in Expo Go). The server already supports it.

## Commands

| Command | What it does |
| --- | --- |
| `npm run typecheck` | TypeScript, strict |
| `npm run lint` | ESLint with Expo's rules; warnings fail |
| `npm test` | Jest and React Native Testing Library |
| `npm run test:ci` | The same with coverage; fails under 80% lines in `src/features/` |
| `npm run generate:api` | Regenerate `src/api/schema.d.ts` from `docs/api/openapi.json` |

Add packages with `npx expo install <name>`, not `npm install`, so versions match the Expo SDK.

Jest's per-test timeout is 20 seconds instead of the default 5 (`testTimeout` in `package.json`).
On a cold cache, as in CI, the first test in a file also pays for compiling React Native, which
alone can take longer than 5 seconds. Once warm, each test runs in well under a second.

## Layout

```
app/                  screens; the file name is the route (Expo Router)
src/api/              generated API types, the typed client, the ApiFailure error type
src/features/<name>/  one folder per feature: screens, hooks, and tests next to them
src/components/       shared UI
src/lib/              configuration and the query client
src/theme/            colors and spacing for light and dark
src/test/             helpers for tests
.maestro/             end-to-end flows (not wired into CI yet)
```

## Rules

- No secrets in the app. Anything named `EXPO_PUBLIC_*` ships inside the bundle and is public.
- Server data goes through TanStack Query and the typed client in `src/api/`. Do not call `fetch`
  directly from a screen.
- Every screen handles loading, empty, error and data states, and has a test for each.
- Colors come from `src/theme`, so dark mode keeps working.
- A release build refuses a backend URL that is not HTTPS (`src/lib/config.ts`).
