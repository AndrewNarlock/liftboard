import { Appearance } from 'react-native';
import { create } from 'zustand';

import { readSecure, writeSecure } from '@/lib/secureStorage';

/** The Theme choice in Settings: follow the phone, or always light, or always dark. */
export type ThemePreference = 'system' | 'light' | 'dark';

/** Where the choice is kept on this device. It is not sent to the server. */
export const THEME_PREFERENCE_KEY = 'liftboard.theme';

const CHOICES: readonly ThemePreference[] = ['system', 'light', 'dark'];

function isThemePreference(value: unknown): value is ThemePreference {
  return typeof value === 'string' && (CHOICES as readonly string[]).includes(value);
}

/**
 * Tells the operating system which appearance the app wants, so native parts (the keyboard, alerts,
 * the status bar) match the app. `system` removes the override.
 *
 * @param preference the user's choice
 */
export function applyThemePreference(preference: ThemePreference): void {
  try {
    Appearance.setColorScheme(preference === 'system' ? 'auto' : preference);
  } catch {
    // Some platforms have no appearance module; the app's own colors still follow the choice.
  }
}

/** The theme choice and how to load and change it. */
interface ThemePreferenceState {
  readonly preference: ThemePreference;
  /** Loads the saved choice. Until it has loaded, the app follows the phone. */
  readonly hydrate: () => Promise<void>;
  /** Changes the choice at once and saves it for next time. */
  readonly setPreference: (preference: ThemePreference) => Promise<void>;
}

/** The theme choice, shared by every screen. */
export const useThemePreference = create<ThemePreferenceState>((set) => ({
  preference: 'system',
  hydrate: async () => {
    const saved = await readSecure(THEME_PREFERENCE_KEY);
    const preference = isThemePreference(saved) ? saved : 'system';
    applyThemePreference(preference);
    set({ preference });
  },
  setPreference: async (preference) => {
    applyThemePreference(preference);
    set({ preference });
    try {
      await writeSecure(THEME_PREFERENCE_KEY, preference);
    } catch {
      // The choice still applies for this session; it is just not remembered.
    }
  },
}));
