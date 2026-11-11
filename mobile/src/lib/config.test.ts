import { resolveApiBaseUrl } from './config';

describe('resolveApiBaseUrl', () => {
  describe('with no URL configured', () => {
    it('points the Android emulator at the host computer', () => {
      expect(resolveApiBaseUrl({ configured: undefined, platform: 'android', isDev: true })).toBe('http://10.0.2.2:8080');
    });

    it('points the iOS simulator at localhost', () => {
      expect(resolveApiBaseUrl({ configured: undefined, platform: 'ios', isDev: true })).toBe('http://localhost:8080');
    });

    it.each([undefined, '', '   '])('refuses to build a release without a URL (%p)', (configured) => {
      expect(() => resolveApiBaseUrl({ configured, platform: 'ios', isDev: false })).toThrow(/must be set/);
    });
  });

  describe('with a URL configured', () => {
    it('uses it and removes trailing slashes and surrounding spaces', () => {
      expect(resolveApiBaseUrl({ configured: '  https://api.example.com//  ', platform: 'ios', isDev: false })).toBe(
        'https://api.example.com',
      );
    });

    it('keeps a path prefix', () => {
      expect(resolveApiBaseUrl({ configured: 'https://example.com/liftboard/', platform: 'ios', isDev: false })).toBe(
        'https://example.com/liftboard',
      );
    });

    it('allows plain http on the local network during development', () => {
      expect(resolveApiBaseUrl({ configured: 'http://192.168.1.50:8080', platform: 'android', isDev: true })).toBe(
        'http://192.168.1.50:8080',
      );
    });

    it('refuses plain http in a release build', () => {
      expect(() => resolveApiBaseUrl({ configured: 'http://api.example.com', platform: 'ios', isDev: false })).toThrow(
        /https/,
      );
    });

    it.each(['api.example.com', 'ftp://api.example.com', 'https://', 'https://api.example.com?x=1', 'https://a b.com', 'javascript:alert(1)'])(
      'rejects a malformed URL (%s)',
      (configured) => {
        expect(() => resolveApiBaseUrl({ configured, platform: 'ios', isDev: true })).toThrow(/http\(s\) URL/);
      },
    );
  });
});
