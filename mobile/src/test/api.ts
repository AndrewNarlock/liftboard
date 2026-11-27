import { jsonResponse, mockFetch } from './render';

/** What a route answers: a JSON body sent with 200, or a function for anything else. */
export type RouteAnswer = unknown | ((request: Request) => Response | Promise<Response>);

function toRegExp(pattern: string): RegExp {
  const escaped = pattern
    .split('*')
    .map((part) => part.replace(/[.+?^${}()|[\]\\]/g, '\\$&'))
    .join('[^/]+');
  return new RegExp(`^${escaped}$`);
}

/**
 * Replaces `fetch` with a small fake backend for one test. Keys are `METHOD /path` or just `/path`
 * (any method); `*` matches one path segment. The first matching route answers; anything else gets
 * a 404 in the API's error format, so a missing route shows up clearly in the test.
 *
 * @param routes for example `{ 'GET /api/v1/users/me': PROFILE, 'POST /api/v1/lifts': (r) => ... }`
 * @returns the fetch mock, to inspect the requests
 */
export function mockApi(routes: Readonly<Record<string, RouteAnswer>>) {
  const compiled = Object.entries(routes).map(([key, answer]) => {
    const [method, path] = key.includes(' ') ? key.split(' ', 2) : [null, key];
    return { method, path: toRegExp(path as string), answer };
  });
  return mockFetch(async (request) => {
    const path = new URL(request.url).pathname;
    for (const route of compiled) {
      if ((route.method === null || route.method === request.method) && route.path.test(path)) {
        return typeof route.answer === 'function'
          ? (route.answer as (r: Request) => Response | Promise<Response>)(request)
          : jsonResponse(200, route.answer);
      }
    }
    return jsonResponse(404, { code: 'NOT_FOUND', status: 404, detail: `No test route for ${request.method} ${path}` });
  });
}

/** The requests a fetch mock received, as `METHOD /path`. */
export function requestsOf(fetchMock: ReturnType<typeof mockFetch>): string[] {
  return fetchMock.mock.calls.map((call) => {
    const request = call[0] as Request;
    return `${request.method} ${new URL(request.url).pathname}`;
  });
}

/** The first request to a path. */
export function requestTo(fetchMock: ReturnType<typeof mockFetch>, method: string, path: string): Request | undefined {
  return fetchMock.mock.calls
    .map((call) => call[0] as Request)
    .find((request) => request.method === method && new URL(request.url).pathname === path);
}
