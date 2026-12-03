import { Platform } from 'react-native';

/** Inputs for {@link resolveApiBaseUrl}; passed in so the rule can be tested without a device. */
export interface ApiBaseUrlInput {
  /** The value of `EXPO_PUBLIC_API_URL`, if set. */
  readonly configured: string | undefined;
  /** `Platform.OS`: `ios`, `android`, and so on. */
  readonly platform: string;
  /** True in development builds, false in builds made for the stores. */
  readonly isDev: boolean;
}

const LOCAL_API_PORT = 8080;

/**
 * Decides which backend the app talks to.
 *
 * - If `EXPO_PUBLIC_API_URL` is set, it wins. A release build refuses anything that is not HTTPS,
 *   so user data can never be sent in clear text by a misconfigured build.
 * - Otherwise a development build falls back to the backend running on this computer. The Android
 *   emulator reaches the host machine at 10.0.2.2; the iOS simulator can use localhost. A real
 *   phone needs `EXPO_PUBLIC_API_URL` set to the computer's address on the local network.
 *
 * @returns the base URL with no trailing slash
 * @throws if a release build has no URL, or the URL is malformed or not HTTPS
 */
export function resolveApiBaseUrl({ configured, platform, isDev }: ApiBaseUrlInput): string {
  const value = configured?.trim();

  if (!value) {
    if (!isDev) {
      throw new Error('EXPO_PUBLIC_API_URL must be set for release builds.');
    }
    const host = platform === 'android' ? '10.0.2.2' : 'localhost';
    return `http://${host}:${LOCAL_API_PORT}`;
  }

  const match = /^(https?):\/\/[^\s/?#]+(\/[^\s?#]*)?$/i.exec(value);
  if (!match) {
    throw new Error('EXPO_PUBLIC_API_URL must be an http(s) URL without a query string or fragment.');
  }
  if (!isDev && match[1]?.toLowerCase() !== 'https') {
    throw new Error('EXPO_PUBLIC_API_URL must use https in release builds.');
  }
  return value.replace(/\/+$/, '');
}

/** The backend this build talks to. Public by design: it ships inside the app bundle. */
export const apiBaseUrl = resolveApiBaseUrl({
  configured: process.env.EXPO_PUBLIC_API_URL,
  platform: Platform.OS,
  isDev: __DEV__,
});

/** Inputs for {@link resolveMapStyleUrl}. */
export interface MapStyleInput {
  /** The configured value, if set. */
  readonly configured: string | undefined;
  /** The style to use when nothing is configured. Defaults to {@link DEFAULT_MAP_STYLE_URL}. */
  readonly fallback?: string;
  /** The setting's name, for the error message. Defaults to `EXPO_PUBLIC_MAP_STYLE_URL`. */
  readonly setting?: string;
}

/**
 * OpenFreeMap's "positron" style: a quiet grey map that lets the gym pins and lift colors stand out.
 * Free, no account or key, OpenStreetMap data (docs/adr/0008, docs/adr/0019).
 */
export const DEFAULT_MAP_STYLE_URL = 'https://tiles.openfreemap.org/styles/positron';

/** OpenFreeMap's "dark" style, for the dark theme (docs/adr/0019). */
export const DEFAULT_DARK_MAP_STYLE_URL = 'https://tiles.openfreemap.org/styles/dark';

/**
 * Decides which map style (streets, labels, colors) the map loads.
 *
 * @returns the configured value if set, otherwise the fallback
 * @throws if the configured value is not an https URL
 */
export function resolveMapStyleUrl({
  configured,
  fallback = DEFAULT_MAP_STYLE_URL,
  setting = 'EXPO_PUBLIC_MAP_STYLE_URL',
}: MapStyleInput): string {
  const value = configured?.trim();
  if (!value) {
    return fallback;
  }
  if (!/^https:\/\/[^\s]+$/i.test(value)) {
    throw new Error(`${setting} must be an https URL.`);
  }
  return value;
}

/**
 * The map styles this build loads, one per theme. Public by design. `EXPO_PUBLIC_MAP_STYLE_URL`
 * replaces the light style and `EXPO_PUBLIC_MAP_STYLE_URL_DARK` the dark one.
 */
export const mapStyleUrls = {
  light: resolveMapStyleUrl({ configured: process.env.EXPO_PUBLIC_MAP_STYLE_URL }),
  dark: resolveMapStyleUrl({
    configured: process.env.EXPO_PUBLIC_MAP_STYLE_URL_DARK,
    fallback: DEFAULT_DARK_MAP_STYLE_URL,
    setting: 'EXPO_PUBLIC_MAP_STYLE_URL_DARK',
  }),
} as const;

/**
 * Where the map opens when the user's location is unknown: the launch area, University Place, WA
 * (docs/PLAN.md section 9 launches in one metro area first).
 */
export const DEFAULT_MAP_CENTER = { latitude: 47.2357, longitude: -122.5504 } as const;
