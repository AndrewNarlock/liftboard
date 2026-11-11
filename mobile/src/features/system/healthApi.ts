import { api, type ApiClient } from '@/api/client';
import { fromThrown, toApiFailure } from '@/api/errors';
import type { HealthResponse } from '@/api/schema';

/**
 * Asks the backend whether it is up.
 *
 * @param client the API client; tests pass their own
 * @returns the health report when the service is working
 * @throws ApiFailure when the server cannot be reached, times out, or reports a problem
 */
export async function fetchHealth(client: ApiClient = api): Promise<HealthResponse> {
  let result;
  try {
    result = await client.GET('/api/v1/health');
  } catch (error) {
    throw fromThrown(error);
  }
  if (result.data) {
    return result.data;
  }
  throw toApiFailure(result.response.status, result.error);
}
