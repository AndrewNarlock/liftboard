import * as Location from 'expo-location';

import type { LatLng } from './gymsApi';

/** What happened when the app asked where the user is. */
export type LocationResult =
  | { readonly status: 'granted'; readonly position: LatLng | null }
  | { readonly status: 'denied' };

/**
 * Reads a rough position, asking for "while using the app" permission first if `prompt` is set.
 * The position stays on the phone, except that search sends it to rank nearby gyms first.
 *
 * @param prompt `true` to show the system prompt if the user has not decided yet; `false` to use
 *     only a permission the user already gave
 */
export async function locateUser(prompt: boolean): Promise<LocationResult> {
  const permission = prompt
    ? await Location.requestForegroundPermissionsAsync()
    : await Location.getForegroundPermissionsAsync();
  if (!permission.granted) {
    return { status: 'denied' };
  }
  try {
    const known = await Location.getLastKnownPositionAsync({ maxAge: 5 * 60_000 });
    const fix = known ?? (await Location.getCurrentPositionAsync({ accuracy: Location.Accuracy.Balanced }));
    return { status: 'granted', position: { latitude: fix.coords.latitude, longitude: fix.coords.longitude } };
  } catch {
    // Location services off, or no fix: the map still works from its default area.
    return { status: 'granted', position: null };
  }
}
