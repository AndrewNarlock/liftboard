import * as SecureStore from 'expo-secure-store';

import { createApiClient, needsAccessToken, setAuthHooks } from '@/api/client';
import { jsonResponse, mockFetch } from '@/test/render';

import { getAccessToken, installAuthHooks, refreshAccessToken, signOut, signOutEverywhere } from './sessionManager';
import { SESSION_KEY, useSessionStore } from './sessionStore';

const store = (SecureStore as unknown as { __store: Map<string, string> }).__store;

function session(overrides: Partial<Record<string, string>> = {}) {
  return {
    userId: 'u1',
    tokenType: 'Bearer',
    accessToken: 'access-1',
    accessTokenExpiresAt: new Date(Date.now() + 15 * 60_000).toISOString(),
    refreshToken: 'refresh-1',
    refreshTokenExpiresAt: new Date(Date.now() + 30 * 86_400_000).toISOString(),
    ...overrides,
  };
}

beforeEach(async () => {
  store.clear();
  setAuthHooks(null);
  await useSessionStore.getState().clear();
});

describe('session store', () => {
  it('keeps the session in the keychain only and restores it at startup', async () => {
    await useSessionStore.getState().setSession(session());

    expect(JSON.parse(store.get(SESSION_KEY) ?? '{}')).toMatchObject({ accessToken: 'access-1', refreshToken: 'refresh-1' });
    useSessionStore.setState({ status: 'loading', session: null });
    await useSessionStore.getState().hydrate();
    expect(useSessionStore.getState().status).toBe('signedIn');
    expect(useSessionStore.getState().session?.userId).toBe('u1');
  });

  it('starts signed out when nothing is saved', async () => {
    useSessionStore.setState({ status: 'loading' });
    await useSessionStore.getState().hydrate();
    expect(useSessionStore.getState().status).toBe('signedOut');
  });

  it('discards a corrupt or expired saved session', async () => {
    store.set(SESSION_KEY, 'not json');
    await useSessionStore.getState().hydrate();
    expect(useSessionStore.getState().status).toBe('signedOut');
    expect(store.has(SESSION_KEY)).toBe(false);

    store.set(SESSION_KEY, JSON.stringify(session({ refreshTokenExpiresAt: '2000-01-01T00:00:00Z' })));
    await useSessionStore.getState().hydrate();
    expect(useSessionStore.getState().status).toBe('signedOut');
  });
});

describe('session manager', () => {
  it('returns the current access token while it is fresh', async () => {
    await useSessionStore.getState().setSession(session());
    const fetchMock = mockFetch(async () => jsonResponse(500, {}));

    expect(await getAccessToken()).toBe('access-1');
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('refreshes a token that is about to expire, once, even for parallel callers', async () => {
    await useSessionStore.getState().setSession(session({ accessTokenExpiresAt: new Date(Date.now() + 10_000).toISOString() }));
    const fetchMock = mockFetch(async () => jsonResponse(200, session({ accessToken: 'access-2', refreshToken: 'refresh-2' })));

    const tokens = await Promise.all([getAccessToken(), getAccessToken(), refreshAccessToken()]);

    expect(tokens).toEqual(['access-2', 'access-2', 'access-2']);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    const body = JSON.parse(await (fetchMock.mock.calls[0]?.[0] as Request).text());
    expect(body).toEqual({ refreshToken: 'refresh-1' });
    expect(useSessionStore.getState().session?.refreshToken).toBe('refresh-2');
  });

  it('signs out when the server ends the session', async () => {
    await useSessionStore.getState().setSession(session());
    mockFetch(async () => jsonResponse(401, { code: 'UNAUTHENTICATED', status: 401, detail: 'ended' }));

    expect(await refreshAccessToken()).toBeNull();
    expect(useSessionStore.getState().status).toBe('signedOut');
  });

  it('keeps the session when the network is down', async () => {
    await useSessionStore.getState().setSession(session());
    mockFetch(async () => {
      throw new TypeError('Network request failed');
    });

    expect(await refreshAccessToken()).toBeNull();
    expect(useSessionStore.getState().status).toBe('signedIn');
  });

  it('returns null with no session', async () => {
    expect(await getAccessToken()).toBeNull();
    expect(await refreshAccessToken()).toBeNull();
  });

  it('signs out locally even when the server cannot be told', async () => {
    await useSessionStore.getState().setSession(session());
    mockFetch(async () => {
      throw new TypeError('offline');
    });

    await signOut();

    expect(useSessionStore.getState().status).toBe('signedOut');
    expect(store.has(SESSION_KEY)).toBe(false);
  });

  it('signs out everywhere through the server', async () => {
    await useSessionStore.getState().setSession(session());
    installAuthHooks();
    const fetchMock = mockFetch(async () => new Response(null, { status: 204 }));

    await signOutEverywhere();

    const request = fetchMock.mock.calls[0]?.[0] as Request;
    expect(new URL(request.url).pathname).toBe('/api/v1/auth/logout-all');
    expect(request.headers.get('Authorization')).toBe('Bearer access-1');
    expect(useSessionStore.getState().status).toBe('signedOut');
  });
});

describe('API client authentication', () => {
  it('sends tokens only to protected endpoints', () => {
    expect(needsAccessToken('/api/v1/users/me')).toBe(true);
    expect(needsAccessToken('/api/v1/auth/logout-all')).toBe(true);
    expect(needsAccessToken('/api/v1/auth/login')).toBe(false);
    expect(needsAccessToken('/api/v1/auth/refresh')).toBe(false);
  });

  it('adds the bearer token, and on 401 refreshes once and repeats the call', async () => {
    const fetchImpl = jest.fn(async (request: RequestInfo | URL) => {
      const auth = (request as Request).headers.get('Authorization');
      return auth === 'Bearer new' ? jsonResponse(200, { status: 'UP' }) : jsonResponse(401, { code: 'UNAUTHENTICATED' });
    });
    const refresh = jest.fn(async () => 'new');
    setAuthHooks({ getAccessToken: async () => 'old', refreshAccessToken: refresh });
    const client = createApiClient('https://api.example.com', { fetchImpl });

    const { response } = await client.GET('/api/v1/users/me');

    expect(response.status).toBe(200);
    expect(refresh).toHaveBeenCalledTimes(1);
    expect(fetchImpl).toHaveBeenCalledTimes(2);
  });

  it('returns the 401 when the session cannot be refreshed', async () => {
    const fetchImpl = jest.fn(async () => jsonResponse(401, { code: 'UNAUTHENTICATED' }));
    setAuthHooks({ getAccessToken: async () => 'old', refreshAccessToken: async () => null });
    const client = createApiClient('https://api.example.com', { fetchImpl });

    const { response } = await client.GET('/api/v1/users/me');

    expect(response.status).toBe(401);
    expect(fetchImpl).toHaveBeenCalledTimes(1);
  });

  it('never sends a token to sign-in endpoints', async () => {
    const fetchImpl = jest.fn(async (_request: RequestInfo | URL) => jsonResponse(200, session()));
    setAuthHooks({ getAccessToken: async () => 'secret', refreshAccessToken: async () => 'secret' });
    const client = createApiClient('https://api.example.com', { fetchImpl });

    await client.POST('/api/v1/auth/login', { body: { email: 'a@example.com', password: 'x' } });

    expect((fetchImpl.mock.calls[0]?.[0] as unknown as Request).headers.get('Authorization')).toBeNull();
  });
});
