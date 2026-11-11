import createClient, { type Client } from 'openapi-fetch';

import { apiBaseUrl } from '@/lib/config';

import type { paths } from './schema';

/** A typed client for the LiftBoard API. Paths, parameters and responses come from the contract. */
export type ApiClient = Client<paths>;

/** How long a call may take before it is abandoned and reported as a timeout. */
export const REQUEST_TIMEOUT_MS = 10_000;

/**
 * Wraps `fetch` so a request is aborted when the server does not answer in time. Without this a
 * request on a bad mobile connection can hang for minutes.
 */
function withTimeout(fetchImpl: typeof fetch, timeoutMs: number): (request: Request) => Promise<Response> {
  return async (request) => {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    try {
      return await fetchImpl(new Request(request, { signal: controller.signal }));
    } finally {
      clearTimeout(timer);
    }
  };
}

/**
 * Creates an API client.
 *
 * @param baseUrl where the backend lives, without a trailing slash
 * @param options `fetchImpl` and `timeoutMs` exist so tests can supply their own
 */
export function createApiClient(
  baseUrl: string,
  options: { fetchImpl?: typeof fetch; timeoutMs?: number } = {},
): ApiClient {
  // Looked up at call time, not creation time, so the client always uses the current global fetch.
  const fetchImpl: typeof fetch = options.fetchImpl ?? ((input, init) => fetch(input, init));
  return createClient<paths>({
    baseUrl,
    headers: { Accept: 'application/json, application/problem+json' },
    fetch: withTimeout(fetchImpl, options.timeoutMs ?? REQUEST_TIMEOUT_MS),
  });
}

/** The client every feature uses. */
export const api: ApiClient = createApiClient(apiBaseUrl);
