import { callApi, callApiNoContent } from '@/api/call';
import { api, type ApiClient } from '@/api/client';
import type { Gym, GymList, GymMap, GymSubmission, ReportGymRequest, SuggestGymRequest } from '@/api/schema';

import { toBboxParam, type MapBounds } from './mapArea';

/** Calls to the gym endpoints. Every function throws `ApiFailure` on failure. */

/** A position in degrees. */
export interface LatLng {
  readonly latitude: number;
  readonly longitude: number;
}

/**
 * openapi-fetch's inferred type for a response that contains a read-only array maps the array's
 * methods away (`toString: {}`), which makes the list unusable. The body is exactly the schema type,
 * so the call's result is typed as that schema type instead.
 */
function asSchema<T>(result: Promise<unknown>): Promise<T> {
  return result as Promise<T>;
}

/** The gyms in a map area (at most 200; `truncated` says there were more). */
export function getGymsInArea(bounds: MapBounds, client: ApiClient = api): Promise<GymMap> {
  return asSchema<GymMap>(callApi(client.GET('/api/v1/gyms', { params: { query: { bbox: toBboxParam(bounds) } } })));
}

/**
 * Searches gyms by name or address.
 *
 * @param text what the user typed (2 to 100 characters)
 * @param near the user's position, to rank nearer gyms first; sent only for this request
 */
export function searchGyms(text: string, near: LatLng | null, client: ApiClient = api): Promise<GymList> {
  const query = near ? { q: text, latitude: near.latitude, longitude: near.longitude } : { q: text };
  return asSchema<GymList>(callApi(client.GET('/api/v1/gyms/search', { params: { query } })));
}

/**
 * Gyms near a point, nearest first, with distances.
 *
 * @param near the point; sent only for this request
 * @param radiusKm how far to look, 1 to 50
 */
export function getNearbyGyms(near: LatLng, radiusKm: number, client: ApiClient = api): Promise<GymList> {
  return asSchema<GymList>(
    callApi(client.GET('/api/v1/gyms/nearby', { params: { query: { latitude: near.latitude, longitude: near.longitude, radiusKm } } })),
  );
}

/** One gym, open or closed. */
export function getGym(id: string, client: ApiClient = api): Promise<Gym> {
  return callApi(client.GET('/api/v1/gyms/{id}', { params: { path: { id } } }));
}

/** Suggests a gym that is missing from the map. A moderator reviews it. */
export function suggestGym(body: SuggestGymRequest, client: ApiClient = api): Promise<GymSubmission> {
  return callApi(client.POST('/api/v1/gyms/suggestions', { body }));
}

/** Reports a problem with a gym. A moderator reviews it. */
export function reportGym(id: string, body: ReportGymRequest, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.POST('/api/v1/gyms/{id}/reports', { params: { path: { id } }, body }));
}
