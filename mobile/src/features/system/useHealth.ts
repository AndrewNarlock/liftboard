import { useQuery, type UseQueryResult } from '@tanstack/react-query';

import type { ApiFailure } from '@/api/errors';
import type { HealthResponse } from '@/api/schema';

import { fetchHealth } from './healthApi';

/** Cache key for the health check. */
export const healthQueryKey = ['system', 'health'] as const;

/**
 * Loads the backend's health and keeps it in the query cache.
 *
 * @returns the query state: loading, the health report, or an {@link ApiFailure}
 */
export function useHealth(): UseQueryResult<HealthResponse, ApiFailure> {
  return useQuery<HealthResponse, ApiFailure>({
    queryKey: healthQueryKey,
    queryFn: () => fetchHealth(),
  });
}
