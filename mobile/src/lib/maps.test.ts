import { DEFAULT_DARK_MAP_STYLE_URL, DEFAULT_MAP_STYLE_URL, mapStyleUrls, resolveMapStyleUrl } from './config';
import { formatDistance, formatWeight, formatWeightNumber, unitLabel } from './units';

describe('resolveMapStyleUrl', () => {
  it('uses OpenFreeMap unless another style is configured', () => {
    expect(resolveMapStyleUrl({ configured: undefined })).toBe(DEFAULT_MAP_STYLE_URL);
    expect(resolveMapStyleUrl({ configured: '  ' })).toBe(DEFAULT_MAP_STYLE_URL);
    expect(resolveMapStyleUrl({ configured: ' https://tiles.example.com/style.json ' })).toBe(
      'https://tiles.example.com/style.json',
    );
  });

  it('refuses a style that is not served over https', () => {
    expect(() => resolveMapStyleUrl({ configured: 'http://tiles.example.com/style.json' })).toThrow('https');
  });

  it('has a dark style for the dark theme, named in its own setting', () => {
    expect(resolveMapStyleUrl({ configured: undefined, fallback: DEFAULT_DARK_MAP_STYLE_URL })).toBe(DEFAULT_DARK_MAP_STYLE_URL);
    expect(() =>
      resolveMapStyleUrl({ configured: 'ftp://x', fallback: DEFAULT_DARK_MAP_STYLE_URL, setting: 'EXPO_PUBLIC_MAP_STYLE_URL_DARK' }),
    ).toThrow('EXPO_PUBLIC_MAP_STYLE_URL_DARK must be an https URL.');
    expect(mapStyleUrls).toEqual({ light: DEFAULT_MAP_STYLE_URL, dark: DEFAULT_DARK_MAP_STYLE_URL });
  });
});

describe('weight parts', () => {
  it('shows the number and the unit separately or together', () => {
    expect(formatWeightNumber(82.5, 'KG')).toBe('82.5');
    expect(formatWeightNumber(183.7, 'LB')).toBe('405');
    expect(unitLabel('KG')).toBe('kg');
    expect(unitLabel('LB')).toBe('lb');
    expect(formatWeight(100, 'KG')).toBe('100 kg');
  });
});

describe('formatDistance', () => {
  it('uses metres and kilometres for kg users', () => {
    expect(formatDistance(847, 'KG')).toBe('850 m');
    expect(formatDistance(2414, 'KG')).toBe('2.4 km');
    expect(formatDistance(23_600, 'KG')).toBe('24 km');
  });

  it('uses miles for lb users', () => {
    expect(formatDistance(2414, 'LB')).toBe('1.5 mi');
    expect(formatDistance(40_000, 'LB')).toBe('25 mi');
  });
});
