import { useColorScheme } from 'react-native';

/** The colors a screen may use. Screens never hard-code a color; they read it from the theme. */
export interface Colors {
  readonly background: string;
  readonly surface: string;
  readonly border: string;
  readonly text: string;
  readonly textMuted: string;
  readonly primary: string;
  readonly onPrimary: string;
  readonly success: string;
  readonly danger: string;
}

/** Light palette. Text colors meet WCAG AA contrast on `background` and `surface`. */
export const lightColors: Colors = {
  background: '#F6F7F9',
  surface: '#FFFFFF',
  border: '#D9DDE3',
  text: '#11181C',
  textMuted: '#55606B',
  primary: '#0B5FFF',
  onPrimary: '#FFFFFF',
  success: '#0E7A3B',
  danger: '#B42318',
};

/** Dark palette. */
export const darkColors: Colors = {
  background: '#0E1114',
  surface: '#171B20',
  border: '#2A3038',
  text: '#ECEEF0',
  textMuted: '#A1ACB8',
  primary: '#5B93FF',
  onPrimary: '#0E1114',
  success: '#4ADE80',
  danger: '#FF8A7A',
};

/** Spacing scale in density-independent pixels. */
export const spacing = { xs: 4, sm: 8, md: 16, lg: 24, xl: 32 } as const;

/** Corner radii. */
export const radius = { sm: 8, md: 12 } as const;

/** Everything a component needs to style itself. */
export interface Theme {
  readonly colors: Colors;
  readonly spacing: typeof spacing;
  readonly radius: typeof radius;
  readonly isDark: boolean;
}

/**
 * Returns the theme that matches the phone's light or dark setting.
 *
 * @returns colors, spacing and radii for the current appearance
 */
export function useTheme(): Theme {
  const isDark = useColorScheme() === 'dark';
  return { colors: isDark ? darkColors : lightColors, spacing, radius, isDark };
}
