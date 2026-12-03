# mobile

The LiftBoard app for iOS and Android: Expo SDK 58, React Native, TypeScript, Expo Router,
TanStack Query, MapLibre for the gym map.

## Run it

```bash
npm install
npm start
```

Then open it one of these ways:

- **Your own phone (simplest):** install the development build (below), scan the QR code. The phone must reach the
  backend, so start the backend with `LIFTBOARD_API_BIND=0.0.0.0` (see `infra/README.md`) and set
  `EXPO_PUBLIC_API_URL=http://<this computer's Wi-Fi address>:8080` in `mobile/.env`.
- **Android emulator:** press `a`. It reaches the backend on this computer with no configuration.
- **iOS simulator:** needs a Mac. On Windows, use an Android phone for now.

**Since Phase 2 the app does not open in Expo Go**: the map needs native code that Expo Go does
not include. Use a development build instead (below). The Android emulator works the same way.

## Development build (needed since Phase 2)

A development build is your own copy of the app with the native code it needs. You make it once
with EAS, Expo's free build service, and only rebuild when native packages change. JavaScript
changes still load instantly from `npm start`.

1. Sign in once: `npx eas-cli login` (your free Expo account).
2. Android: `npx eas-cli build --platform android --profile development`. It builds in the cloud
   (the free plan queues builds, so it can take a while) and gives you a link and QR code.
3. Open the link on your phone and install the app (allow installing from your browser if asked).
4. Start the bundler with `npm start`, open the LiftBoard app, and pick this computer from the list
   or scan the QR code.

iPhone builds need the Apple Developer Program; that comes at the end of the project.

The map loads OpenFreeMap's free styles, "positron" in the light theme and "dark" in the dark
theme, unless `EXPO_PUBLIC_MAP_STYLE_URL` or `EXPO_PUBLIC_MAP_STYLE_URL_DARK` is set
(docs/adr/0008, docs/adr/0019).
Gyms come from your local database; import them first (tools/gym-import/README.md).

## Push notifications (Phase 5)

The app gets an Expo push token after you sign in and allow notifications, and the backend sends
pushes through Expo's free push service (docs/adr/0017). The notification list in the app works
without any of this; only the pushes need it.

- **A new development build** is needed once, because Phase 5 added the native `expo-notifications`
  package: run the EAS build command above again and install the new build.
- **Android needs Firebase Cloud Messaging**, free: create a Firebase project, add an Android app
  with the package name `com.liftboard.app`, download its `google-services.json`, and upload an FCM
  v1 service account key to EAS (`npx eas-cli credentials`, Android, "Google Service Account Key for
  Push Notifications"). The `google-services.json` file then has to be wired into the build; that is
  a small change to make once the file exists. Until then, Android cannot get a push token and the
  app quietly works without pushes.
- Locally the backend sends pushes itself (it runs the worker's jobs too). Pushes wait a minute so
  quick ones group, come at most every 15 minutes, and at most five a day.

## Trying sign-up in development

1. Start the backend as above. With no mail server configured it writes every email to its log.
2. In the app, tap **Create an account** and fill in the form.
3. Find the line `DEVELOPMENT EMAIL (not sent)` in the backend's log. The 6-digit code is in it.
   Type it into the app and you are signed in.

Password reset works the same way. Profile pictures are stored on this computer, in
`~/.liftboard/media`.

**Sign in with Apple** needs an iPhone build; the backend must accept the audience
`com.liftboard.app` (`LIFTBOARD_APPLE_AUDIENCES`). **Google sign-in** is not in the app yet: it needs Google OAuth
client ids and a development build (the development build can carry it once the client ids exist). The server already supports it.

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
app/                  screens; the file name is the route (Expo Router). app/(app)/(tabs) holds
                      the four tabs (Map, Feed, Inbox, You); other screens open above them
src/api/              generated API types, the typed client, the ApiFailure error type
src/features/<name>/  one folder per feature: screens, hooks, and tests next to them
src/components/       shared UI
src/lib/              configuration and the query client
src/theme/            light and dark colors, lift plate colors, spacing, and the saved Theme choice
assets/icons/         the line icons, tinted with theme colors at run time
src/test/             helpers for tests
.maestro/             end-to-end flows (not wired into CI yet)
```

## Rules

- No secrets in the app. Anything named `EXPO_PUBLIC_*` ships inside the bundle and is public.
- Server data goes through TanStack Query and the typed client in `src/api/`. Do not call `fetch`
  directly from a screen.
- Every screen handles loading, empty, error and data states, and has a test for each.
- Colors come from `useTheme()` in `src/theme`, so both themes keep working. A new color goes in
  both palettes (docs/adr/0019).
- A release build refuses a backend URL that is not HTTPS (`src/lib/config.ts`).
