import { create } from 'zustand';

import type { Session } from '@/api/schema';
import { deleteSecure, readSecure, writeSecure } from '@/lib/secureStorage';

/** Where the session lives in the keychain. */
export const SESSION_KEY = 'liftboard.session';

/** The tokens the app keeps. A subset of the server's `Session`. */
export interface StoredSession {
  readonly userId: string;
  readonly accessToken: string;
  readonly accessTokenExpiresAt: string;
  readonly refreshToken: string;
  readonly refreshTokenExpiresAt: string;
}

/** Where sign-in stands: still reading the keychain, signed out, or signed in. */
export type SessionStatus = 'loading' | 'signedOut' | 'signedIn';

interface SessionState {
  readonly status: SessionStatus;
  readonly session: StoredSession | null;
  /** Reads the saved session at startup. */
  hydrate(): Promise<void>;
  /** Saves a new session after sign-in or refresh. */
  setSession(session: Session): Promise<void>;
  /** Forgets the session on this device. */
  clear(): Promise<void>;
}

/** Turns the server's response into what the app stores. */
export function toStoredSession(session: Session): StoredSession {
  return {
    userId: session.userId,
    accessToken: session.accessToken,
    accessTokenExpiresAt: session.accessTokenExpiresAt,
    refreshToken: session.refreshToken,
    refreshTokenExpiresAt: session.refreshTokenExpiresAt,
  };
}

function isStoredSession(value: unknown): value is StoredSession {
  if (typeof value !== 'object' || value === null) {
    return false;
  }
  const v = value as Record<string, unknown>;
  return ['userId', 'accessToken', 'accessTokenExpiresAt', 'refreshToken', 'refreshTokenExpiresAt'].every(
    (key) => typeof v[key] === 'string',
  );
}

/**
 * The signed-in session, kept in memory for speed and in the keychain so it survives restarts.
 * Tokens are never logged and never written anywhere else.
 */
export const useSessionStore = create<SessionState>()((set) => ({
  status: 'loading',
  session: null,
  async hydrate() {
    const raw = await readSecure(SESSION_KEY);
    let session: StoredSession | null = null;
    if (raw) {
      try {
        const parsed: unknown = JSON.parse(raw);
        if (isStoredSession(parsed) && Date.parse(parsed.refreshTokenExpiresAt) > Date.now()) {
          session = parsed;
        }
      } catch {
        session = null;
      }
    }
    if (!session && raw) {
      await deleteSecure(SESSION_KEY);
    }
    set({ session, status: session ? 'signedIn' : 'signedOut' });
  },
  async setSession(response) {
    const session = toStoredSession(response);
    await writeSecure(SESSION_KEY, JSON.stringify(session));
    set({ session, status: 'signedIn' });
  },
  async clear() {
    await deleteSecure(SESSION_KEY);
    set({ session: null, status: 'signedOut' });
  },
}));
