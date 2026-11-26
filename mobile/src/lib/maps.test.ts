import { DEFAULT_MAP_STYLE_URL, resolveMapStyleUrl } from './config';
import { formatDistance } from './units';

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
