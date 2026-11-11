import { QueryClient } from '@tanstack/react-query';

import { ApiFailure } from '@/api/errors';

const MAX_RETRIES = 2;

/**
 * Decides whether a failed query is tried again. Retrying a request the server rejected (wrong
 * input, not allowed, not found) cannot succeed and only wastes battery and data.
 *
 * @param failureCount how many times the query has failed so far
 * @param error what the last attempt threw
 */
export function shouldRetry(failureCount: number, error: unknown): boolean {
  if (failureCount >= MAX_RETRIES) {
    return false;
  }
  return error instanceof ApiFailure ? error.isRetryable : true;
}

/**
 * Creates the app's query client with the defaults every screen shares.
 *
 * @returns a new client; the app creates one at startup, tests create one per test
 */
export function createQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: {
        retry: shouldRetry,
        staleTime: 30_000,
      },
      mutations: {
        retry: false,
      },
    },
  });
}
