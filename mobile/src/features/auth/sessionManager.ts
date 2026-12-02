import { setAuthHooks } from '@/api/client';
import { ApiFailure } from '@/api/errors';
import type { Session } from '@/api/schema';

import { unregisterForPushes } from '../notifications/pushRegistration';

import { logout, logoutEverywhere, refreshSession } from './authApi';
import { useSessionStore } from './sessionStore';

/** Refresh this long before the access token expires, to allow for slow networks and clock drift. */
export const REFRESH_MARGIN_MS = 60_000;

let inFlight: Promise<string | null> | null = null;

/**
 * Gets a new access token with the stored refresh token.
 *
 * Only one refresh runs at a time: concurrent callers share it. That matters because each refresh
 * token works once, and sending the same one twice would look like token theft to the server,
 * which then ends the session (docs/security.md).
 *
 * @returns the new access token, or `null` if there is no session or the server ended it
 */
export function refreshAccessToken(): Promise<string | null> {
  if (!inFlight) {
    inFlight = runRefresh().finally(() => {
      inFlight = null;
    });
  }
  return inFlight;
}

async function runRefresh(): Promise<string | null> {
  const session = useSessionStore.getState().session;
  if (!session) {
    return null;
  }
  try {
    const next = await refreshSession(session.refreshToken);
    await useSessionStore.getState().setSession(next);
    return next.accessToken;
  } catch (error) {
    if (error instanceof ApiFailure && error.kind === 'api' && error.status === 401) {
      // The server ended the session (expired, revoked or reused): sign out on this device.
      await useSessionStore.getState().clear();
    }
    // On a network error keep the session: the next call will try again.
    return null;
  }
}

/**
 * Returns an access token that is not about to expire, refreshing it first if needed.
 *
 * @param now the current time in milliseconds; tests pass their own
 */
export async function getAccessToken(now: number = Date.now()): Promise<string | null> {
  const session = useSessionStore.getState().session;
  if (!session) {
    return null;
  }
  if (Date.parse(session.accessTokenExpiresAt) - now > REFRESH_MARGIN_MS) {
    return session.accessToken;
  }
  return (await refreshAccessToken()) ?? null;
}

/** Connects the API client to the session. Called once at startup. */
export function installAuthHooks(): void {
  setAuthHooks({ getAccessToken: () => getAccessToken(), refreshAccessToken });
}

/**
 * Saves a session the server just issued (after signup, login or social sign-in).
 *
 * @param session the server's response
 */
export async function signedIn(session: Session): Promise<void> {
  await useSessionStore.getState().setSession(session);
}

/**
 * Signs out on this device. The server is told so the refresh token stops working, but the device
 * forgets the session even if that call fails (for example when offline).
 */
export async function signOut(): Promise<void> {
  const session = useSessionStore.getState().session;
  // While the access token still works, so this device stops getting the account's pushes.
  await unregisterForPushes();
  await useSessionStore.getState().clear();
  if (session) {
    try {
      await logout(session.refreshToken);
    } catch {
      // The token expires on its own; the device has already forgotten it.
    }
  }
}

/** Signs out on every device, then on this one. */
export async function signOutEverywhere(): Promise<void> {
  await unregisterForPushes();
  await logoutEverywhere();
  await useSessionStore.getState().clear();
}

/** Forgets the session without telling the server, for example after the account was deleted. */
export async function forgetSession(): Promise<void> {
  await useSessionStore.getState().clear();
}
