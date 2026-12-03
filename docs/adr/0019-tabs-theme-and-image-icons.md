# ADR 0019: Bottom tabs, a saved light or dark theme, and icons as tinted images

- Status: accepted
- Date: 2026-12-02

## Context

The mobile app reached its screens through buttons on the map (Feed, Notifications, Me) and a
stack of headers, so most screens showed their title twice and the app felt clunky. The redesign
("map first, plate colors") needs a bottom tab bar with a Log button in the middle, a dark theme
with a System / Light / Dark setting that is remembered, icons, and a map that matches each theme.

docs/PLAN.md section 2 asks before adding a dependency, and any new native module means a new
development build for testers. The app runs on Expo SDK 58.

## Decision

- **Navigation:** the JS tabs that ship inside expo-router (`expo-router/js-tabs`) hold Map, Feed,
  Inbox and You, drawn by our own `src/components/TabBar.tsx`. The round Log button in the middle
  is not a tab: it opens `/lifts/new` as a sheet over the current tab. Every other screen is pushed
  above the tabs in the signed-in stack, so the tab bar hides there. Pushed screens draw their own
  large title and the bar above them only holds the back arrow. Route URLs do not change (`/map`,
  `/feed`, `/notifications`, `/profile`).
- **Theme:** two palettes in `src/theme`, light and dark, each with one color per lift taken from
  competition plates (squat blue, bench yellow, deadlift red, overhead press green, unused since ADR 0020 removed that lift). Screens read
  them through `useTheme()`. The Theme choice is a small Zustand store saved on the phone with the
  existing secure storage wrapper (`liftboard.theme`); it is never sent to the server.
  `Appearance.setColorScheme` keeps native parts such as the keyboard and alerts in step.
- **Icons:** 28 line icons stored as 72 by 72 black PNGs in `assets/icons`, tinted with the theme
  color at run time through one `Icon` component.
- **Type:** the phone's system font.
- **Map styles:** OpenFreeMap "positron" (a quiet grey map, so pins and plate colors stand out) for
  the light theme and OpenFreeMap "dark" for the dark theme. `EXPO_PUBLIC_MAP_STYLE_URL` still
  replaces the light style, and the new `EXPO_PUBLIC_MAP_STYLE_URL_DARK` replaces the dark one. This
  changes the default style named in ADR 0008 from "liberty" to "positron".

## Alternatives considered

- **React Navigation's bottom tabs package, or native tabs:** neither is installed, and native tabs
  make a raised Log button in the middle of the bar hard. expo-router's JS tabs are already there.
- **`@expo/vector-icons` or `react-native-svg`:** new dependencies, and `react-native-svg` is native
  code that needs a new development build. Plain images cover the icons the app needs.
- **AsyncStorage for the theme choice:** a new native dependency for one short value that the
  existing secure storage holds fine.
- **A custom font (for example Rubik through `expo-font`):** `expo-font` is a native module, so it
  needs a new development build and a new dependency.
- **Following the phone only, with no setting:** simpler, but people asked to choose the theme.
- **Keeping "liberty" as the light map:** its colorful roads and parks compete with the gym pins.

## Consequences

- No new packages and no new native code: restarting Metro picks up the redesign, and testers keep
  their current development build.
- Colors come from the theme. A hard-coded color is a bug, and a new color goes in both palettes.
- Changing or adding an icon means drawing a new PNG (see `mobile/assets/icons/README.md`).
- The tab bar is hidden on pushed screens such as a gym page, which keeps back navigation simple.
- Revisit a custom font and native tabs the next time a new development build is needed anyway.
