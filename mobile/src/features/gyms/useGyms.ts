import { keepPreviousData, useMutation, useQuery, type UseQueryResult } from '@tanstack/react-query';

import type { ApiFailure } from '@/api/errors';
import type { Gym, GymList, GymMap, GymSubmission, ReportGymRequest, SuggestGymRequest } from '@/api/schema';

import { getGym, getGymsInArea, reportGym, searchGyms, suggestGym, type LatLng } from './gymsApi';
import { toBboxParam, type MapBounds } from './mapArea';

/** Gyms rarely change, so a map area stays fresh for a minute (the server caches for five). */
const STALE_MS = 60_000;

/**
 * Loads the gyms in the visible map area. While a new area loads, the previous gyms stay on the map
 * instead of flashing away.
 *
 * @param bounds the visible area, or `null` before the map has reported one
 */
export function useGymsInArea(bounds: MapBounds | null): UseQueryResult<GymMap, ApiFailure> {
  return useQuery<GymMap, ApiFailure>({
    queryKey: ['gyms', 'area', bounds ? toBboxParam(bounds) : null],
    queryFn: () => getGymsInArea(bounds as MapBounds),
    enabled: bounds !== null,
    staleTime: STALE_MS,
    placeholderData: keepPreviousData,
  });
}

/**
 * Searches gyms. Runs only once the text has at least 2 characters.
 *
 * @param text the (debounced) search text
 * @param near the user's position, if known
 */
export function useGymSearch(text: string, near: LatLng | null): UseQueryResult<GymList, ApiFailure> {
  const trimmed = text.trim();
  return useQuery<GymList, ApiFailure>({
    queryKey: ['gyms', 'search', trimmed, near?.latitude ?? null, near?.longitude ?? null],
    queryFn: () => searchGyms(trimmed, near),
    enabled: trimmed.length >= 2,
    staleTime: STALE_MS,
  });
}

/** Loads one gym; waits while there is no id. */
export function useGym(id: string | undefined): UseQueryResult<Gym, ApiFailure> {
  return useQuery<Gym, ApiFailure>({ queryKey: ['gyms', 'one', id], queryFn: () => getGym(id ?? ''), enabled: id !== undefined });
}

/** Sends a missing-gym suggestion. */
export function useSuggestGym() {
  return useMutation<GymSubmission, ApiFailure, SuggestGymRequest>({ mutationFn: (body) => suggestGym(body) });
}

/** Sends a report about a gym. */
export function useReportGym(id: string) {
  return useMutation<void, ApiFailure, ReportGymRequest>({ mutationFn: (body) => reportGym(id, body) });
}
