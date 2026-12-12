import { fireEvent, screen, waitFor } from '@testing-library/react-native';
import { router } from 'expo-router';

import type { Achievement, AchievementsPage, MyProgress } from '@/api/schema';
import { mockApi, requestTo } from '@/test/api';
import { jsonResponse, renderWithProviders } from '@/test/render';

import { ProfileHeader } from '../profile/ProfileHeader';

import { AchievementsScreen } from './AchievementsScreen';
import { Badge } from './Badge';
import { badgeArt, burstAngles, bySection, goalFraction, goalText, levelProgress, shareText, TIER_LOOKS } from './badgeRules';
import { CelebrationOverlay } from './CelebrationOverlay';
import { ShowcaseRow } from './ShowcaseRow';
import { deviceTimeZone, useTimeZoneSync } from './useProgress';

const ME = { id: 'u1', username: 'sam_lifts', unitPreference: 'KG', profileVisibility: 'PUBLIC' };
const LEVEL = { level: 4, totalXp: 600, levelStartXp: 387, nextLevelXp: 580 + 207 };

function achievement(key: string, overrides: Partial<Achievement> = {}): Achievement {
  return {
    key,
    name: key,
    description: `How to earn ${key}`,
    category: 'GETTING_STARTED',
    tier: 'BRONZE',
    xp: 100,
    premium: false,
    secret: false,
    earned: false,
    verified: false,
    ...overrides,
  } as Achievement;
}

const FIRST_REP = achievement('first_rep', { name: 'First Rep', earned: true, earnedAt: '2026-12-01T18:00:00Z' });
const BENCH_2 = achievement('bench_2_plates', {
  name: 'Bench: 2 Plates',
  category: 'STRENGTH',
  tier: 'SILVER',
  goal: { current: 80, target: 100, unit: 'KG' },
});
const WARMING_UP = achievement('warming_up', {
  name: 'Warming Up',
  category: 'SHOWING_UP',
  goal: { current: 7, target: 10, unit: 'COUNT' },
});
const SECRET = achievement('secret_1', { name: 'Secret badge', category: 'SECRET', secret: true });

function page(overrides: Partial<AchievementsPage> = {}): AchievementsPage {
  return {
    level: LEVEL,
    visible: true,
    earnedCount: 1,
    totalCount: 53,
    showcase: [],
    achievements: [FIRST_REP, WARMING_UP, BENCH_2, SECRET],
    ...overrides,
  };
}

beforeEach(() => {
  jest.clearAllMocks();
});

describe('badge rules', () => {
  it('draws plate clubs as plates, totals as pounds, secrets as hidden and the rest as icons', () => {
    expect(badgeArt({ key: 'bench_2_plates', category: 'STRENGTH', secret: false, earned: false })).toEqual({
      kind: 'plate',
      plate: 'BENCH',
      text: '2',
    });
    expect(badgeArt({ key: 'deadlift_1_plate', category: 'STRENGTH', secret: false, earned: true })).toEqual({
      kind: 'plate',
      plate: 'DEADLIFT',
      text: '1',
    });
    expect(badgeArt({ key: 'club_1200', category: 'STRENGTH', secret: false, earned: true })).toEqual({
      kind: 'plate',
      plate: 'TOTAL',
      text: '1.2K',
    });
    expect(badgeArt({ key: 'secret_2', category: 'SECRET', secret: true, earned: false })).toEqual({ kind: 'hidden' });
    expect(badgeArt({ key: 'night_owl', category: 'SECRET', secret: true, earned: true })).toEqual({
      kind: 'icon',
      icon: 'moon',
    });
    expect(badgeArt({ key: 'champion', category: 'PREMIUM', secret: false, earned: false })).toEqual({
      kind: 'icon',
      icon: 'check',
    });
  });

  it('writes progress in the lifter’s unit', () => {
    expect(goalText({ current: 7, target: 10, unit: 'COUNT' }, 'KG')).toBe('7 of 10');
    expect(goalText({ current: 80, target: 100, unit: 'KG' }, 'KG')).toBe('80 kg of 100 kg');
    expect(goalText({ current: 80, target: 100, unit: 'KG' }, 'LB')).toMatch(/lb of .* lb/);
    expect(goalText({ current: 0, target: 1, unit: 'DONE' }, 'KG')).toBe('Not yet');
    expect(goalFraction({ current: 7, target: 10, unit: 'COUNT' })).toBeCloseTo(0.7);
    expect(goalFraction({ current: 120, target: 100, unit: 'KG' })).toBe(1);
  });

  it('works out the XP into a level, and the top level is full', () => {
    expect(levelProgress({ totalXp: 150, levelStartXp: 100, nextLevelXp: 225 })).toEqual({
      into: 50,
      needed: 125,
      fraction: 0.4,
    });
    expect(levelProgress({ totalXp: 90_000_000, levelStartXp: 85_944_152, nextLevelXp: null }).fraction).toBe(1);
  });

  it('groups badges into sections in page order and drops empty ones', () => {
    expect(bySection([SECRET, BENCH_2, FIRST_REP]).map((s) => s.category)).toEqual(['GETTING_STARTED', 'STRENGTH', 'SECRET']);
    expect(shareText('First Rep')).toBe('I just earned the First Rep badge on LiftBoard!');
  });

  it('reads the phone’s time zone', () => {
    expect(typeof deviceTimeZone()).toBe('string');
  });

  it('sends the phone’s time zone once when the signed-in app starts, ignoring failures', async () => {
    const fetchMock = mockApi({ 'PUT /api/v1/users/me/time-zone': () => jsonResponse(500, { code: 'INTERNAL_ERROR', status: 500 }) });
    function SyncTimeZone() {
      useTimeZoneSync();
      return null;
    }
    await renderWithProviders(<SyncTimeZone />);

    await waitFor(() => expect(requestTo(fetchMock, 'PUT', '/api/v1/users/me/time-zone')).toBeDefined());
    const body = JSON.parse(await (requestTo(fetchMock, 'PUT', '/api/v1/users/me/time-zone') as Request).text());
    expect(body).toEqual({ timeZone: deviceTimeZone() });
  });
});

// Badges are hidden from screen readers (the button around one is announced), so queries include hidden parts.
const HIDDEN = { includeHiddenElements: true };

describe('Badge', () => {
  it('gets flashier with each tier', () => {
    expect(TIER_LOOKS.BRONZE.points).toBe(0);
    expect(TIER_LOOKS.SILVER.points).toBeLessThan(TIER_LOOKS.GOLD.points);
    expect(TIER_LOOKS.GOLD.points).toBeLessThan(TIER_LOOKS.PLATINUM.points);
    expect(TIER_LOOKS.GOLD.sparkles).toBeLessThan(TIER_LOOKS.PLATINUM.sparkles);
    expect(Object.entries(TIER_LOOKS).filter(([, look]) => look.shimmer).map(([tier]) => tier)).toEqual(['PLATINUM']);
    expect(burstAngles(12)).toEqual([0, 30, 60]);
    expect(burstAngles(0)).toEqual([]);
  });

  it('draws an earned platinum badge with points, a halo, sparkles and a shimmer', async () => {
    await renderWithProviders(<Badge achievement={achievement('lifer', { tier: 'PLATINUM', earned: true })} />);
    expect(screen.getAllByTestId('badge-point', HIDDEN)).toHaveLength(4);
    expect(screen.getByTestId('badge-glow', HIDDEN)).toBeTruthy();
    expect(screen.getAllByTestId('badge-sparkle', HIDDEN)).toHaveLength(3);
    expect(await screen.findByTestId('badge-shimmer', HIDDEN)).toBeTruthy();
  });

  it('keeps the shape of a locked badge but none of the shine', async () => {
    await renderWithProviders(<Badge achievement={achievement('lifer', { tier: 'PLATINUM', earned: false })} />);
    expect(screen.getAllByTestId('badge-point', HIDDEN)).toHaveLength(4);
    expect(screen.queryByTestId('badge-glow', HIDDEN)).toBeNull();
    expect(screen.queryByTestId('badge-sparkle', HIDDEN)).toBeNull();
    expect(screen.queryByTestId('badge-shimmer', HIDDEN)).toBeNull();
  });

  it('keeps a bronze badge plain', async () => {
    await renderWithProviders(<Badge achievement={achievement('first_rep', { earned: true })} />);
    expect(screen.queryByTestId('badge-point', HIDDEN)).toBeNull();
    expect(screen.queryByTestId('badge-sparkle', HIDDEN)).toBeNull();
    expect(screen.queryByTestId('badge-shimmer', HIDDEN)).toBeNull();
  });
});

describe('ProfileHeader and ShowcaseRow', () => {
  it('shows the level next to the name', async () => {
    await renderWithProviders(<ProfileHeader name="Sam" username="sam_lifts" level={12} />);
    expect(screen.getByText('Level 12')).toBeOnTheScreen();
  });

  it('shows the picked badges and opens every badge', async () => {
    await renderWithProviders(
      <ShowcaseRow showcase={[FIRST_REP]} username="kim_1" isSelf={false} earnedCount={4} />,
    );
    expect(screen.getByText('First Rep')).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Achievements, 4 earned' }));

    expect(router.push).toHaveBeenCalledWith({ pathname: '/achievements/[username]', params: { username: 'kim_1' } });
  });

  it('invites you to pick badges on your own profile', async () => {
    await renderWithProviders(<ShowcaseRow showcase={[]} username="sam_lifts" isSelf earnedCount={0} />);
    await fireEvent.press(screen.getByRole('button', { name: 'Pick badges to show on your profile' }));
    expect(router.push).toHaveBeenCalledWith('/achievements');
  });

  it('shows only the link on someone else’s profile with no badges picked', async () => {
    await renderWithProviders(<ShowcaseRow showcase={[]} username="kim_1" isSelf={false} earnedCount={0} />);
    expect(screen.queryByText('Pick badges to show')).toBeNull();
    expect(screen.getByRole('button', { name: 'Achievements, 0 earned' })).toBeOnTheScreen();
  });
});

describe('AchievementsScreen', () => {
  it('lists my badges by section with progress, and masks secrets', async () => {
    mockApi({ 'GET /api/v1/users/me': ME, 'GET /api/v1/users/sam_lifts/achievements': page() });
    await renderWithProviders(<AchievementsScreen />);

    expect(await screen.findByText('Level 4')).toBeOnTheScreen();
    expect(screen.getByText('1 of 53 earned')).toBeOnTheScreen();
    expect(screen.getByText('Getting started')).toBeOnTheScreen();
    expect(screen.getByText('7 of 10')).toBeOnTheScreen();
    expect(screen.getByText('80 kg of 100 kg')).toBeOnTheScreen();
    expect(screen.getByRole('button', { name: 'Secret badge, not earned' })).toBeOnTheScreen();
    expect(screen.getByRole('progressbar')).toBeOnTheScreen();
  });

  it('puts an earned badge on my profile from its sheet', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/users/sam_lifts/achievements': page(),
      'PUT /api/v1/users/me/showcase': page({ showcase: [FIRST_REP] }),
    });
    await renderWithProviders(<AchievementsScreen />);
    await fireEvent.press(await screen.findByRole('button', { name: 'First Rep, earned' }));
    expect(screen.getByText('How to earn first_rep')).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Show on my profile' }));

    await waitFor(() => expect(requestTo(fetchMock, 'PUT', '/api/v1/users/me/showcase')).toBeDefined());
    expect(await requestTo(fetchMock, 'PUT', '/api/v1/users/me/showcase')!.json()).toEqual({ keys: ['first_rep'] });
    expect(await screen.findByRole('button', { name: 'Remove from my profile' })).toBeOnTheScreen();
  });

  it('shares a badge through the post composer', async () => {
    mockApi({ 'GET /api/v1/users/me': ME, 'GET /api/v1/users/sam_lifts/achievements': page() });
    await renderWithProviders(<AchievementsScreen />);
    await fireEvent.press(await screen.findByRole('button', { name: 'First Rep, earned' }));

    await fireEvent.press(screen.getByRole('button', { name: 'Share to feed' }));

    expect(router.push).toHaveBeenCalledWith({
      pathname: '/posts/new',
      params: { text: 'I just earned the First Rep badge on LiftBoard!' },
    });
  });

  it('will not add a fourth badge', async () => {
    const full = page({
      showcase: [FIRST_REP, achievement('a', { earned: true }), achievement('b', { earned: true })],
      achievements: [FIRST_REP, achievement('c', { name: 'Gym Rat', earned: true })],
    });
    mockApi({ 'GET /api/v1/users/me': ME, 'GET /api/v1/users/sam_lifts/achievements': full });
    await renderWithProviders(<AchievementsScreen />);
    await fireEvent.press(await screen.findByRole('button', { name: 'Gym Rat, earned' }));

    expect(screen.getByRole('button', { name: 'Show on my profile' })).toBeDisabled();
    expect(screen.getByText('You can show 3 badges. Remove one first.')).toBeOnTheScreen();
  });

  it('shows only the level for a followers-only profile I do not follow', async () => {
    mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/users/kim_1/achievements': page({ visible: false, achievements: [], earnedCount: 0 }),
    });
    await renderWithProviders(<AchievementsScreen username="kim_1" />);

    expect(await screen.findByText('Level 4')).toBeOnTheScreen();
    expect(screen.getByText(/for followers only/)).toBeOnTheScreen();
    expect(screen.queryByRole('progressbar')).toBeNull();
  });

  it('says when a lifter is not available', async () => {
    mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/users/gone_1/achievements': () =>
        jsonResponse(404, { code: 'NOT_FOUND', status: 404, detail: 'No such user.' }),
    });
    await renderWithProviders(<AchievementsScreen username="gone_1" />);
    expect(await screen.findByText('This lifter is not available.')).toBeOnTheScreen();
  });
});

describe('CelebrationOverlay', () => {
  it('celebrates new badges and a level-up once', async () => {
    const progress: MyProgress = { level: LEVEL, unseen: [FIRST_REP], levelUpFrom: 2 };
    const fetchMock = mockApi({
      'GET /api/v1/users/me/progress': progress,
      'POST /api/v1/users/me/progress/seen': () => new Response(null, { status: 204 }),
    });
    await renderWithProviders(<CelebrationOverlay />);

    expect(await screen.findByText('Level 4!')).toBeOnTheScreen();
    expect(screen.getByText('You went from level 2 to level 4.')).toBeOnTheScreen();
    expect(screen.getByText('+100 XP')).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Nice' }));

    await waitFor(() => expect(requestTo(fetchMock, 'POST', '/api/v1/users/me/progress/seen')).toBeDefined());
    await waitFor(() => expect(screen.queryByText('Level 4!')).toBeNull());
  });

  it('shows nothing when there is nothing new', async () => {
    mockApi({ 'GET /api/v1/users/me/progress': { level: LEVEL, unseen: [] } });
    await renderWithProviders(<CelebrationOverlay />);
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Nice' })).toBeNull());
  });
});
