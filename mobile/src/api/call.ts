import { ApiFailure, fromThrown, toApiFailure } from './errors';

/** The shape every `openapi-fetch` call resolves to. */
interface FetchResult<T> {
  readonly data?: T;
  readonly error?: unknown;
  readonly response: Response;
}

/**
 * Runs an API call and returns its data, or throws one {@link ApiFailure} for every way it can fail.
 *
 * @param request the pending call, for example `api.GET('/api/v1/users/me')`
 * @returns the response body
 * @throws ApiFailure for network errors, timeouts and error responses
 */
export async function callApi<T>(request: Promise<FetchResult<T>>): Promise<T> {
  let result: FetchResult<T>;
  try {
    result = await request;
  } catch (error) {
    throw fromThrown(error);
  }
  if (result.response.ok && result.data !== undefined) {
    return result.data;
  }
  throw result.response.ok
    ? new ApiFailure('api', 'The server sent an empty response.', { status: result.response.status })
    : toApiFailure(result.response.status, result.error);
}

/**
 * Like {@link callApi}, for calls that answer with no body (202 or 204).
 *
 * @param request the pending call
 * @throws ApiFailure for network errors, timeouts and error responses
 */
export async function callApiNoContent(request: Promise<FetchResult<unknown>>): Promise<void> {
  let result: FetchResult<unknown>;
  try {
    result = await request;
  } catch (error) {
    throw fromThrown(error);
  }
  if (!result.response.ok) {
    throw toApiFailure(result.response.status, result.error);
  }
}
