import { act, renderHook } from '@testing-library/react-native';
import * as SecureStore from 'expo-secure-store';
import { Appearance } from 'react-native';

import { applyThemePreference, darkTheme, lightTheme, THEME_PREFERENCE_KEY, useTheme, useThemePreference } from './index';

// What the phone is set to, as the color scheme hook reports it.
const mockSystem: { scheme: 'light' | 'dark' | null } = { scheme: 'light' };
jest.mock('react-native/Libraries/Utilities/useColorScheme', () => ({
  __esModule: true,
  default: () => mockSystem.scheme,
}));

const store = jest.mocked(SecureStore);

beforeEach(() => {
  jest.clearAllMocks();
  mockSystem.scheme = 'light';
  useThemePreference.setState({ preference: 'system' });
});

describe('useTheme', () => {
  it('follows the phone when the choice is System', async () => {
    const { result, rerender } = await renderHook(() => useTheme());
    expect(result.current).toBe(lightTheme);

    mockSystem.scheme = 'dark';
    await rerender({});
    expect(result.current).toBe(darkTheme);
    expect(result.current.isDark).toBe(true);
  });

  it('keeps a fixed choice whatever the phone says', async () => {
    mockSystem.scheme = 'dark';
    useThemePreference.setState({ preference: 'light' });
    const { result } = await renderHook(() => useTheme());
    expect(result.current).toBe(lightTheme);

    mockSystem.scheme = 'light';
    await act(() => useThemePreference.setState({ preference: 'dark' }));
    expect(result.current).toBe(darkTheme);
  });

  it('gives every lift a plate color in both themes', () => {
    for (const theme of [lightTheme, darkTheme]) {
      expect(Object.keys(theme.plates).sort()).toEqual(['BENCH', 'DEADLIFT', 'SQUAT', 'TOTAL']);
    }
    expect(darkTheme.colors.background).not.toBe(lightTheme.colors.background);
  });
});

describe('theme preference', () => {
  it('tells the system which appearance to use, and removes the override for System', () => {
    const setColorScheme = jest.spyOn(Appearance, 'setColorScheme').mockImplementation(() => undefined);

    applyThemePreference('dark');
    applyThemePreference('system');

    expect(setColorScheme).toHaveBeenNthCalledWith(1, 'dark');
    expect(setColorScheme).toHaveBeenNthCalledWith(2, 'auto');
  });

  it('survives a platform without an appearance module', () => {
    jest.spyOn(Appearance, 'setColorScheme').mockImplementation(() => {
      throw new Error('not available');
    });

    expect(() => applyThemePreference('light')).not.toThrow();
  });

  it('saves a new choice on the phone and applies it at once', async () => {
    jest.spyOn(Appearance, 'setColorScheme').mockImplementation(() => undefined);

    await useThemePreference.getState().setPreference('dark');

    expect(useThemePreference.getState().preference).toBe('dark');
    expect(store.setItemAsync).toHaveBeenCalledWith(THEME_PREFERENCE_KEY, 'dark', expect.anything());
  });

  it('keeps the choice for this session when it cannot be saved', async () => {
    jest.spyOn(Appearance, 'setColorScheme').mockImplementation(() => undefined);
    store.setItemAsync.mockRejectedValueOnce(new Error('keychain locked'));

    await useThemePreference.getState().setPreference('light');

    expect(useThemePreference.getState().preference).toBe('light');
  });

  it('loads the saved choice, and falls back to System for anything else', async () => {
    const setColorScheme = jest.spyOn(Appearance, 'setColorScheme').mockImplementation(() => undefined);
    store.getItemAsync.mockResolvedValueOnce('dark');
    await useThemePreference.getState().hydrate();
    expect(useThemePreference.getState().preference).toBe('dark');
    expect(setColorScheme).toHaveBeenLastCalledWith('dark');

    store.getItemAsync.mockResolvedValueOnce('purple');
    await useThemePreference.getState().hydrate();
    expect(useThemePreference.getState().preference).toBe('system');
    expect(setColorScheme).toHaveBeenLastCalledWith('auto');
  });
});
