import { shortDate, timeAgo } from './dates';

describe('dates', () => {
  const now = new Date('2026-11-27T12:00:00Z');

  it('says how long ago something happened', () => {
    expect(timeAgo('2026-11-27T11:59:30Z', now)).toBe('just now');
    expect(timeAgo('2026-11-27T11:55:00Z', now)).toBe('5m');
    expect(timeAgo('2026-11-27T09:00:00Z', now)).toBe('3h');
    expect(timeAgo('2026-11-25T12:00:00Z', now)).toBe('2d');
    expect(timeAgo('2026-11-01T12:00:00Z', now)).toBe(shortDate('2026-11-01T12:00:00Z'));
  });

  it('never says a time in the future is ago', () => {
    expect(timeAgo('2026-11-27T12:05:00Z', now)).toBe('just now');
  });

  it('writes a short date', () => {
    expect(shortDate('2026-11-27T12:00:00Z')).toMatch(/^2[67] Nov 2026$/);
  });
});
