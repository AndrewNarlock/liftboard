import createClient, { type Client } from 'openapi-fetch';

import { apiBaseUrl } from '@/lib/config';

import type { paths } from './schema';

/** A typed client for the LiftBoard API. Paths, parameters and responses come from the contract. */
export type ApiClient = Client<paths>;

/** How long a call may take before it is abandoned and reported as a timeout. */
export const REQUEST_TIMEOUT_MS = 10_000;

/**
 * How the client gets and renews access tokens. The auth feature provides this at startup
 * (see `features/auth/sessionManager.ts`), so this file does not depend on any feature.
 */
export interface AuthHooks {
  /** A current access token, refreshed first if it is about to expire; `null` when signed out. */
  getAccessToken(): Promise<string | null>;
  /** Gets a new access token after the server refused the current one; `null` if the session ended. */
  refreshAccessToken(): Promise<string | null>;
}

let authHooks: AuthHooks | null = null;

/**
 * Installs or removes the token hooks.
 *
 * @param hooks the hooks, or `null` to send no tokens
 */
export function setAuthHooks(hooks: AuthHooks | null): void {
  authHooks = hooks;
}

/**
 * Sign-in endpoints never get an access token: they are public, and an expired token sent to
 * them would be refused before the endpoint even ran. Signing out everywhere is the exception.
 */
export function needsAccessToken(pathname: string): boolean {
  return !pathname.startsWith('/api/v1/auth/') || pathname === '/api/v1/auth/logout-all';
}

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

function withBearer(request: Request, token: string): Request {
  const headers = new Headers(request.headers);
  headers.set('Authorization', `Bearer ${token}`);
  return new Request(request, { headers });
}

/**
 * Adds the access token to protected calls. If the server answers 401, the token is renewed once
 * and the call is repeated; if that fails too, the 401 is returned and the session has ended.
 */
function withAuth(send: (request: Request) => Promise<Response>): (request: Request) => Promise<Response> {
  return async (request) => {
    const hooks = authHooks;
    if (!hooks || !needsAccessToken(new URL(request.url).pathname)) {
      return send(request);
    }
    const token = await hooks.getAccessToken();
    if (!token) {
      return send(request);
    }
    // Kept before sending, because a request body can only be read once.
    const retry = request.clone();
    const response = await send(withBearer(request, token));
    if (response.status !== 401) {
      return response;
    }
    const fresh = await hooks.refreshAccessToken();
    return fresh ? send(withBearer(retry, fresh)) : response;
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
    fetch: withAuth(withTimeout(fetchImpl, options.timeoutMs ?? REQUEST_TIMEOUT_MS)),
  });
}

/**
 * Turns a URL from the API, which may be relative in local development (media URLs), into an
 * absolute one.
 *
 * @param url an absolute URL, or a path starting with `/`
 * @returns an absolute URL
 */
export function absoluteUrl(url: string): string {
  return url.startsWith('/') ? `${apiBaseUrl}${url}` : url;
}

/** The client every feature uses. */
export const api: ApiClient = createApiClient(apiBaseUrl);
