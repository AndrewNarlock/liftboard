import type { LatLng } from './gymsApi';

/**
 * Reads a position passed between screens as route parameters (which are always strings).
 *
 * @returns the position, or `null` if either value is missing or out of range
 */
export function parsePosition(latitude: string | undefined, longitude: string | undefined): LatLng | null {
  if (latitude === undefined || longitude === undefined || latitude.trim() === '' || longitude.trim() === '') {
    return null;
  }
  const lat = Number(latitude);
  const lon = Number(longitude);
  if (!Number.isFinite(lat) || !Number.isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180) {
    return null;
  }
  return { latitude: lat, longitude: lon };
}
