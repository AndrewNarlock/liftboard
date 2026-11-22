import { create } from 'zustand';

/** A first-time Apple or Google sign-in waiting for the user to fill in their profile. */
export interface PendingSocialSignIn {
  readonly provider: 'APPLE' | 'GOOGLE';
  readonly idToken: string;
  readonly nonce?: string;
  /** The provider's email, shown on the form so the user knows which account is being created. */
  readonly email?: string;
}

interface PendingState {
  readonly pending: PendingSocialSignIn | null;
  set(pending: PendingSocialSignIn | null): void;
}

/**
 * Holds the provider's token in memory only, between the sign-in sheet and the profile form. It is
 * never stored, never put in a navigation URL, and gone when the app closes. Provider tokens expire
 * within minutes anyway.
 */
export const usePendingSocialSignIn = create<PendingState>()((set) => ({
  pending: null,
  set: (pending) => set({ pending }),
}));
