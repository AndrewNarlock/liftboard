import { useColorScheme } from 'react-native';

import { useThemePreference } from './preference';

export { applyThemePreference, THEME_PREFERENCE_KEY, useThemePreference, type ThemePreference } from './preference';

/** The colors a screen may use. Screens never hard-code a color; they read it from the theme. */
export interface Colors {
  /** Behind every screen. */
  readonly background: string;
  /** Raised things that sit on the background: sheets, cards, the search bar on the map. */
  readonly surface: string;
  /** Quiet fills: chips, text fields, secondary buttons, tiles. */
  readonly fill: string;
  /** A fill one step stronger than `fill`, for the selected part of a segmented control in dark mode. */
  readonly fillStrong: string;
  /** Outlines that must stay visible, such as an empty switch track. */
  readonly border: string;
  /** Hairlines between rows. */
  readonly divider: string;
  readonly text: string;
  /** Secondary text. Meets WCAG AA (4.5:1) on `background`, `surface` and `fill`. */
  readonly textMuted: string;
  /** The main action color: near-black on light, near-white on dark. */
  readonly primary: string;
  /** Text and icons on `primary`. */
  readonly onPrimary: string;
  readonly success: string;
  readonly danger: string;
  /** A light tint of `danger`, behind error messages. */
  readonly dangerTint: string;
  /** Dims what is behind a sheet. */
  readonly scrim: string;
  /** Under floating things on the map. */
  readonly shadow: string;
}

/** The boards that have a plate color: the three lifts, and the total. */
export type PlateKey = 'SQUAT' | 'BENCH' | 'DEADLIFT' | 'TOTAL';

/**
 * How one lift is drawn. Each lift wears the color of a competition plate, and the heaviest lift
 * gets the heaviest plate: deadlift red (25 kg), squat blue (20 kg), bench yellow (15 kg). The
 * total has no plate and uses the text color.
 */
export interface PlateColors {
  /** The disc's fill. */
  readonly color: string;
  /** The letter on the disc. Meets 4.5:1 on `color`. */
  readonly on: string;
  /** Lines in charts; on light backgrounds yellow is darkened so a thin line stays visible. */
  readonly line: string;
  /** A soft background for rows and cards about this lift, such as "your place". */
  readonly tint: string;
  /** Secondary text on `tint`. */
  readonly onTint: string;
}

/** Light palette. Text colors meet WCAG AA contrast on `background`, `surface` and `fill`. */
export const lightColors: Colors = {
  background: '#FFFFFF',
  surface: '#FFFFFF',
  fill: '#F1F3F5',
  fillStrong: '#FFFFFF',
  border: '#D3D7DC',
  divider: '#EDEFF2',
  text: '#16181C',
  textMuted: '#5B626C',
  primary: '#16181C',
  onPrimary: '#FFFFFF',
  success: '#0E7A3B',
  danger: '#B42318',
  dangerTint: '#FDECEA',
  scrim: 'rgba(22, 24, 28, 0.45)',
  shadow: 'rgba(22, 24, 28, 0.16)',
};

/** Dark palette. */
export const darkColors: Colors = {
  background: '#0F1114',
  surface: '#1A1D22',
  fill: '#262A30',
  fillStrong: '#3A3F47',
  border: '#3A3F47',
  divider: '#24282E',
  text: '#EEF0F2',
  textMuted: '#A1AAB4',
  primary: '#EEF0F2',
  onPrimary: '#121417',
  success: '#4ADE80',
  danger: '#FF8A7A',
  dangerTint: '#3A1D1A',
  scrim: 'rgba(0, 0, 0, 0.6)',
  shadow: 'rgba(0, 0, 0, 0.5)',
};

/** The green of a 10 kg competition plate, for drawing plates on the bar. No lift wears it. */
export const PLATE_GREEN = '#1A7F45';

/** Plate colors on the light palette. */
export const lightPlates: Readonly<Record<PlateKey, PlateColors>> = {
  SQUAT: { color: '#1D4ED8', on: '#FFFFFF', line: '#1D4ED8', tint: '#EEF3FE', onTint: '#4A5260' },
  BENCH: { color: '#F5B700', on: '#16181C', line: '#C99400', tint: '#FEF6DD', onTint: '#4D4A40' },
  DEADLIFT: { color: '#D7263D', on: '#FFFFFF', line: '#D7263D', tint: '#FCEBED', onTint: '#59474A' },
  TOTAL: { color: '#16181C', on: '#FFFFFF', line: '#16181C', tint: '#F1F3F5', onTint: '#5B626C' },
};

/** Plate colors on the dark palette. Blue is lifted a little so it stands out on near-black. */
export const darkPlates: Readonly<Record<PlateKey, PlateColors>> = {
  SQUAT: { color: '#2F64E8', on: '#FFFFFF', line: '#5C86F2', tint: '#172340', onTint: '#B4C0D6' },
  BENCH: { color: '#F5B700', on: '#16181C', line: '#F5B700', tint: '#2E2610', onTint: '#D6CBB0' },
  DEADLIFT: { color: '#D7263D', on: '#FFFFFF', line: '#EC4A5E', tint: '#331418', onTint: '#D9B9BD' },
  TOTAL: { color: '#EEF0F2', on: '#121417', line: '#EEF0F2', tint: '#262A30', onTint: '#A1AAB4' },
};

/** Spacing scale in density-independent pixels. */
export const spacing = { xs: 4, sm: 8, md: 16, lg: 24, xl: 32 } as const;

/** Corner radii: small for inputs, medium for buttons and cards, large for sheets. */
export const radius = { sm: 10, md: 16, lg: 24, pill: 999 } as const;

/** Everything a component needs to style itself. */
export interface Theme {
  readonly colors: Colors;
  readonly plates: Readonly<Record<PlateKey, PlateColors>>;
  readonly spacing: typeof spacing;
  readonly radius: typeof radius;
  readonly isDark: boolean;
}

/** The light theme. One object, so components that compare themes do not re-render for nothing. */
export const lightTheme: Theme = { colors: lightColors, plates: lightPlates, spacing, radius, isDark: false };

/** The dark theme. */
export const darkTheme: Theme = { colors: darkColors, plates: darkPlates, spacing, radius, isDark: true };

/**
 * Returns the theme the user chose in Settings: light, dark, or the phone's own setting (the
 * default).
 *
 * @returns colors, plate colors, spacing and radii for the current appearance
 */
export function useTheme(): Theme {
  const preference = useThemePreference((state) => state.preference);
  const system = useColorScheme();
  const isDark = preference === 'dark' || (preference === 'system' && system === 'dark');
  return isDark ? darkTheme : lightTheme;
}
