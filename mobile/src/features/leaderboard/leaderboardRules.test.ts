import { createApiClient } from '@/api/client';
import { formatTargetWeight } from '@/lib/units';
import { requestsOf } from '@/test/api';
import { jsonResponse, mockFetch } from '@/test/render';

import { ageGroupLabel, bracketLabel, ordinal } from './labels';
import { defaultFilters, getBeatThis, getBoardOptions, getGymRecords, getLeaderboard, getLifterStats } from './leaderboardApi';
import { barHeights } from './ProgressChart';

const client = createApiClient('https://api.test', { fetchImpl: (input, init) => fetch(input, init) });

function queryOf(fetchMock: ReturnType<typeof mockFetch>, index = 0): URLSearchParams {
  return new URL((fetchMock.mock.calls[index]?.[0] as Request).url).searchParams;
}

describe('labels', () => {
  it('shows age groups the way people say them', () => {
    expect(ageGroupLabel('AGE_18_24')).toBe('18-24');
    expect(ageGroupLabel('AGE_55_59')).toBe('55-59');
    expect(ageGroupLabel('AGE_60_PLUS')).toBe('60+');
  });

  it('shows a row’s bracket, or nothing when the lifter hides it', () => {
    expect(bracketLabel({ ageGroup: 'AGE_30_34', weightClass: '83' })).toBe('30-34, 83 kg');
    expect(bracketLabel({ ageGroup: undefined, weightClass: '120+' })).toBe('120+ kg');
    expect(bracketLabel({ ageGroup: undefined, weightClass: undefined })).toBe('');
  });

  it('turns ranks into ordinals', () => {
    expect([1, 2, 3, 4, 11, 12, 13, 21, 22, 23, 101, 111, 112].map(ordinal)).toEqual([
      '1st', '2nd', '3rd', '4th', '11th', '12th', '13th', '21st', '22nd', '23rd', '101st', '111th', '112th',
    ]);
  });
});

describe('targets and charts', () => {
  it('rounds "Beat this" targets up so the shown number still wins', () => {
    expect(formatTargetWeight(120.5, 'KG')).toBe('120.5 kg');
    expect(formatTargetWeight(120.3, 'KG')).toBe('120.5 kg');
    expect(formatTargetWeight(120, 'KG')).toBe('120 kg');
    // 120.5 kg is 265.66 lb: 266 lb beats it, 265 lb would not.
    expect(formatTargetWeight(120.5, 'LB')).toBe('266 lb');
    expect(formatTargetWeight(45.359237, 'LB')).toBe('100 lb');
  });

  it('scales bars so the lowest is visible and the highest is full', () => {
    expect(barHeights([])).toEqual([]);
    expect(barHeights([100, 100])).toEqual([1, 1]);
    barHeights([100, 150, 200]).forEach((h, i) => expect(h).toBeCloseTo([0.2, 0.6, 1][i]!));
  });
});

describe('leaderboardApi', () => {
  it('sends only the filters that are set; a weight class without a division is an open class', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, { board: 'SQUAT', tier: 'UNVERIFIED', rows: [] }));

    await getLeaderboard('g1', defaultFilters(), undefined, undefined, client);
    await getLeaderboard('g1', { ...defaultFilters('TOTAL'), weightClass: '83', ageGroup: 'AGE_25_29' }, 'c1', 10, client);
    await getLeaderboard('g1', { ...defaultFilters('BENCH'), division: 'MEN', weightClass: '120+', singlesOnly: true }, undefined, undefined, client);

    expect(Object.fromEntries(queryOf(fetchMock, 0))).toEqual({ board: 'SQUAT', tier: 'UNVERIFIED', range: 'ALL_TIME', singlesOnly: 'false' });
    const second = Object.fromEntries(queryOf(fetchMock, 1));
    expect(second).toEqual({
      board: 'TOTAL',
      tier: 'UNVERIFIED',
      range: 'ALL_TIME',
      singlesOnly: 'false',
      ageGroup: 'AGE_25_29',
      weightClass: '83',
      cursor: 'c1',
      limit: '10',
    });
    expect(queryOf(fetchMock, 2).get('weightClass')).toBe('120+');
    expect((fetchMock.mock.calls[2]?.[0] as Request).url).toContain('weightClass=120%2B');
  });

  it('sends only "my bracket" in place of the bracket filters, to the board and the card alike', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, {}));
    const mine = { ...defaultFilters('BENCH'), myBracket: true, division: 'MEN' as const, ageGroup: 'AGE_30_34' as const, weightClass: '83' };

    await getLeaderboard('g1', mine, undefined, undefined, client);
    await getBeatThis('g1', mine, client);

    const expected = { board: 'BENCH', tier: 'UNVERIFIED', range: 'ALL_TIME', singlesOnly: 'false', myBracket: 'true' };
    expect(Object.fromEntries(queryOf(fetchMock, 0))).toEqual(expected);
    expect(Object.fromEntries(queryOf(fetchMock, 1))).toEqual(expected);
  });

  it('calls the card, records, options and stats endpoints', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, {}));

    await getBeatThis('g1', { ...defaultFilters('DEADLIFT'), division: 'WOMEN', ageGroup: 'AGE_40_44' }, client);
    await getGymRecords('g1', client);
    await getBoardOptions(client);
    await getLifterStats('sam_lifts', client);

    expect(requestsOf(fetchMock)).toEqual([
      'GET /api/v1/gyms/g1/leaderboard/beat-this',
      'GET /api/v1/gyms/g1/records',
      'GET /api/v1/leaderboard/options',
      'GET /api/v1/users/sam_lifts/lift-stats',
    ]);
    expect(Object.fromEntries(queryOf(fetchMock, 0))).toEqual({
      board: 'DEADLIFT',
      tier: 'UNVERIFIED',
      range: 'ALL_TIME',
      singlesOnly: 'false',
      division: 'WOMEN',
      ageGroup: 'AGE_40_44',
    });
  });
});
