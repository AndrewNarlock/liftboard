import { fireEvent, screen, waitFor } from '@testing-library/react-native';
import * as Location from 'expo-location';
import { router } from 'expo-router';

import { mockApi, requestTo } from '@/test/api';
import { board, boardRow, EMPTY_LIFTS, EMPTY_POSTS, emptyStats, publicProfile } from '@/test/fixtures';
import { jsonResponse, renderWithProviders } from '@/test/render';

import { PublicProfileScreen } from '../profile/PublicProfileScreen';

import { LiftHistory } from './LiftHistory';
import { LogLiftScreen } from './LogLiftScreen';

jest.mock('expo-location', () => ({
  Accuracy: { Balanced: 3 },
  requestForegroundPermissionsAsync: jest.fn(),
  getForegroundPermissionsAsync: jest.fn(),
  getLastKnownPositionAsync: jest.fn(),
  getCurrentPositionAsync: jest.fn(),
}));

const location = jest.mocked(Location);
const RECENT = new Date(Date.now() - 2 * 24 * 60 * 60 * 1000).toISOString();
const OLD = new Date(Date.now() - 40 * 24 * 60 * 60 * 1000).toISOString();
const PROFILE = { id: 'u1', username: 'sam_lifts', unitPreference: 'KG', bodyWeightKg: 82.5, bodyWeightRecordedAt: RECENT };
const IRON = { id: 'g1', name: 'Iron Temple', address: '1 Main St', latitude: 47.25, longitude: -122.45, status: 'ACTIVE', source: 'OSM' };
const LOGGED = {
  id: 'l1',
  gymId: 'g1',
  gymName: 'Iron Temple',
  liftType: 'SQUAT',
  weightKg: 140,
  reps: 5,
  e1rmKg: 163.34,
  verificationStatus: 'UNVERIFIED',
  performedAt: '2026-11-27T12:00:00Z',
};

beforeEach(() => {
  jest.clearAllMocks();
  location.getForegroundPermissionsAsync.mockResolvedValue({ granted: false } as never);
});

function logBackend(overrides: Record<string, unknown> = {}) {
  return mockApi({
    'GET /api/v1/users/me': PROFILE,
    'GET /api/v1/gyms/nearby': { gyms: [{ ...IRON, distanceMeters: 120 }] },
    'GET /api/v1/gyms/search': { gyms: [{ id: 'g2', name: 'Steel Barn', latitude: 47.3, longitude: -122.5 }] },
    'POST /api/v1/lifts': () => jsonResponse(201, LOGGED),
    'GET /api/v1/gyms/g1/leaderboard': board([], { viewer: boardRow(3, 'sam_lifts', { isViewer: true }) }),
    'GET /api/v1/gyms/g1': IRON,
    ...overrides,
  });
}

async function fill(liftLabel: string, weight: string, reps: string) {
  await fireEvent.press(screen.getByRole('radio', { name: liftLabel }));
  await fireEvent.changeText(screen.getByLabelText('Weight (kg)'), weight);
  await fireEvent.changeText(screen.getByLabelText('Reps'), reps);
}

describe('LogLiftScreen', () => {
  it('logs a lift at the gym from the route and shows the new rank', async () => {
    const fetchMock = logBackend();
    await renderWithProviders(<LogLiftScreen gymId="g1" />);

    expect(await screen.findByLabelText('Gym Iron Temple')).toBeOnTheScreen();
    await waitFor(() => expect(screen.getByLabelText('Your body weight (kg)').props.value).toBe('82.5'));
    await fill('Squat', '140', '5');
    await fireEvent.press(screen.getByRole('button', { name: 'Log lift' }));

    expect(await screen.findByText("You're 3rd at Iron Temple")).toBeOnTheScreen();
    expect(screen.getByText('Squat: 140 kg × 5')).toBeOnTheScreen();
    expect(screen.getByText('Estimated max: 163.3 kg')).toBeOnTheScreen();
    const body = await requestTo(fetchMock, 'POST', '/api/v1/lifts')!.json();
    expect(body).toEqual({ liftType: 'SQUAT', weightKg: 140, reps: 5, gymId: 'g1' });

    await fireEvent.press(screen.getByRole('button', { name: 'See the board' }));
    expect(router.replace).toHaveBeenCalledWith({ pathname: '/gyms/[id]', params: { id: 'g1' } });
    await fireEvent.press(screen.getByRole('button', { name: 'Log another' }));
    expect(await screen.findByRole('button', { name: 'Log lift' })).toBeOnTheScreen();
  });

  it('posts the lift only when the lifter taps Post it, with an optional caption', async () => {
    const fetchMock = logBackend({
      'POST /api/v1/posts': () => jsonResponse(201, { id: 'p1', kind: 'RECORD', audience: 'PUBLIC', author: { username: 'sam_lifts' }, likeCount: 0, commentCount: 0, likedByMe: false, isMine: true, createdAt: '2026-11-27T12:00:00Z' }),
    });
    await renderWithProviders(<LogLiftScreen gymId="g1" />);
    await screen.findByLabelText('Gym Iron Temple');
    await waitFor(() => expect(screen.getByLabelText('Your body weight (kg)').props.value).toBe('82.5'));
    await fill('Squat', '140', '5');
    await fireEvent.press(screen.getByRole('button', { name: 'Log lift' }));
    await screen.findByText("You're 3rd at Iron Temple");
    expect(requestTo(fetchMock, 'POST', '/api/v1/posts')).toBeUndefined();

    await fireEvent.changeText(screen.getByLabelText('Caption (optional)'), '  Easy  ');
    await fireEvent.press(screen.getByRole('button', { name: 'Post it' }));

    expect(await screen.findByText(/Posted. It shows on Nearby/)).toBeOnTheScreen();
    expect(await requestTo(fetchMock, 'POST', '/api/v1/posts')!.json()).toEqual({ liftId: 'l1', body: 'Easy', audience: 'PUBLIC' });
    await fireEvent.press(screen.getByRole('button', { name: 'See the post' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/posts/[id]', params: { id: 'p1' } });
  });

  it('posts the lift for followers only when the lifter chooses so', async () => {
    const fetchMock = logBackend({
      'POST /api/v1/posts': () => jsonResponse(201, { id: 'p1', kind: 'RECORD', audience: 'FOLLOWERS', author: { username: 'sam_lifts' }, likeCount: 0, commentCount: 0, likedByMe: false, isMine: true, createdAt: '2026-11-27T12:00:00Z' }),
    });
    await renderWithProviders(<LogLiftScreen gymId="g1" />);
    await screen.findByLabelText('Gym Iron Temple');
    await waitFor(() => expect(screen.getByLabelText('Your body weight (kg)').props.value).toBe('82.5'));
    await fill('Squat', '140', '5');
    await fireEvent.press(screen.getByRole('button', { name: 'Log lift' }));
    await screen.findByText("You're 3rd at Iron Temple");

    await fireEvent.press(screen.getByRole('radio', { name: 'Followers only' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Post it' }));

    expect(await screen.findByText(/Posted to your followers/)).toBeOnTheScreen();
    expect(await requestTo(fetchMock, 'POST', '/api/v1/posts')!.json()).toEqual({ liftId: 'l1', audience: 'FOLLOWERS' });
  });

  it('picks the nearest gym when location is allowed and sends the position with the lift', async () => {
    location.getForegroundPermissionsAsync.mockResolvedValue({ granted: true } as never);
    location.getLastKnownPositionAsync.mockResolvedValue({ coords: { latitude: 47.251, longitude: -122.451 } } as never);
    const fetchMock = logBackend({
      'GET /api/v1/gyms/g1/leaderboard': board([], { viewer: boardRow(1, 'sam_lifts', { isViewer: true }) }),
    });
    await renderWithProviders(<LogLiftScreen />);

    expect(await screen.findByText('Nearest gym to you')).toBeOnTheScreen();
    await fill('Squat', '140', '5');
    await fireEvent.press(screen.getByRole('button', { name: 'Log lift' }));

    expect(await screen.findByText('You hold the squat record at Iron Temple')).toBeOnTheScreen();
    const body = await requestTo(fetchMock, 'POST', '/api/v1/lifts')!.json();
    expect(body).toEqual(expect.objectContaining({ gymId: 'g1', latitude: 47.251, longitude: -122.451 }));
    expect(location.requestForegroundPermissionsAsync).not.toHaveBeenCalled();
  });

  it('lets the user search for the gym when location is off', async () => {
    const fetchMock = logBackend({
      'GET /api/v1/gyms/g2/leaderboard': board([]),
      'POST /api/v1/lifts': () => jsonResponse(201, { ...LOGGED, gymId: 'g2', gymName: 'Steel Barn' }),
    });
    await renderWithProviders(<LogLiftScreen />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Log lift' }));
    expect(await screen.findByText('Choose the gym you lifted at.')).toBeOnTheScreen();

    await fireEvent.changeText(screen.getByLabelText('Find your gym'), 'steel');
    await fireEvent.press(await screen.findByRole('button', { name: 'Choose Steel Barn' }));
    expect(screen.getByLabelText('Gym Steel Barn')).toBeOnTheScreen();
    await fill('Bench', '100', '1');
    await fireEvent.press(screen.getByRole('button', { name: 'Log lift' }));

    expect(await screen.findByText(/hidden from leaderboards/)).toBeOnTheScreen();
    expect((await requestTo(fetchMock, 'POST', '/api/v1/lifts')!.json()).gymId).toBe('g2');
  });

  it('asks for a new body weight when the last one is old, and checks the form first', async () => {
    const fetchMock = logBackend({ 'GET /api/v1/users/me': { ...PROFILE, bodyWeightRecordedAt: OLD } });
    await renderWithProviders(<LogLiftScreen gymId="g1" />);
    await screen.findByLabelText('Gym Iron Temple');

    expect(screen.getByText(/more than 30 days old/)).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Log lift' }));
    expect(screen.getByText('Choose a lift.')).toBeOnTheScreen();
    expect(screen.getByText('Enter your body weight. It places your lift in the right weight class.')).toBeOnTheScreen();
    expect(requestTo(fetchMock, 'POST', '/api/v1/lifts')).toBeUndefined();

    await fill('Deadlift', '200', '3');
    await fireEvent.changeText(screen.getByLabelText('Your body weight (kg)'), '84');
    await fireEvent.press(screen.getByRole('button', { name: 'Log lift' }));

    await screen.findByText('Lift logged');
    expect((await requestTo(fetchMock, 'POST', '/api/v1/lifts')!.json()).bodyWeightKg).toBe(84);
  });

  it('shows the server’s field errors and other failures', async () => {
    logBackend({
      'POST /api/v1/lifts': () =>
        jsonResponse(400, {
          code: 'VALIDATION_FAILED',
          status: 400,
          detail: 'The lift was not accepted.',
          errors: [{ field: 'gymId', message: 'this gym is closed' }],
        }),
    });
    await renderWithProviders(<LogLiftScreen gymId="g1" />);
    await screen.findByLabelText('Gym Iron Temple');
    await fill('Squat', '100', '1');

    await fireEvent.press(screen.getByRole('button', { name: 'Log lift' }));
    expect(await screen.findByText('This gym is closed.')).toBeOnTheScreen();
  });

  it('explains the daily limit', async () => {
    logBackend({ 'POST /api/v1/lifts': () => jsonResponse(429, { code: 'RATE_LIMITED', status: 429, detail: 'Too many attempts.' }) });
    await renderWithProviders(<LogLiftScreen gymId="g1" />);
    await screen.findByLabelText('Gym Iron Temple');
    await fill('Squat', '100', '1');

    await fireEvent.press(screen.getByRole('button', { name: 'Log lift' }));
    expect(await screen.findByText('Too many attempts. Please wait a moment and try again.')).toBeOnTheScreen();
  });

  it('steps the weight and reps, shows the plates, the set with its estimate, and where it would land by weight', async () => {
    logBackend({ 'GET /api/v1/gyms/g1/leaderboard': board([boardRow(1, 'jo', { scoreKg: 190 }), boardRow(2, 'ann', { scoreKg: 180 })]) });
    await renderWithProviders(<LogLiftScreen gymId="g1" />);
    await screen.findByLabelText('Gym Iron Temple');

    await fireEvent.press(screen.getByRole('radio', { name: 'Squat' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Add 2.5 kg' }));
    expect(screen.getByLabelText('Weight (kg)')).toHaveDisplayValue('20');
    expect(screen.getByLabelText('Just the bar')).toBeOnTheScreen();
    await fireEvent.changeText(screen.getByLabelText('Weight (kg)'), '140');
    expect(screen.getByLabelText('Each side: 2 × 25 kg, 1 × 10 kg')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'One rep more' }));
    expect(screen.getByLabelText('Reps')).toHaveDisplayValue('1');

    expect(await screen.findByLabelText('Your set: 140 kg × 1. That would put you 3rd at Iron Temple.')).toBeOnTheScreen();
    await fireEvent.changeText(screen.getByLabelText('Reps'), '10');
    // More reps raise the estimate, not the weight on the bar: the place stays the same.
    expect(
      await screen.findByLabelText('Your set: 140 kg × 10. Estimated max 186.7 kg. That would put you 3rd at Iron Temple.'),
    ).toBeOnTheScreen();
    await fireEvent.changeText(screen.getByLabelText('Weight (kg)'), '200');
    expect(await screen.findByLabelText(/That would take the squat record at Iron Temple\.$/)).toBeOnTheScreen();
  });

  it('starts with the lift from the route, says when my best already holds my place, and leaves rank out when I am off the boards', async () => {
    logBackend();
    const view = await renderWithProviders(<LogLiftScreen gymId="g1" liftType="SQUAT" />);
    await screen.findByLabelText('Gym Iron Temple');
    expect(screen.getByRole('radio', { name: 'Squat' })).toBeChecked();
    await fireEvent.changeText(screen.getByLabelText('Weight (kg)'), '140');
    await fireEvent.changeText(screen.getByLabelText('Reps'), '5');
    expect(
      await screen.findByLabelText('Your set: 140 kg × 5. Estimated max 163.3 kg. Your best here is 170 kg, so you stay 3rd.'),
    ).toBeOnTheScreen();
    await view.unmount();

    logBackend({ 'GET /api/v1/users/me': { ...PROFILE, showOnLeaderboards: false } });
    await renderWithProviders(<LogLiftScreen gymId="g1" liftType="CURL" />);
    await screen.findByLabelText('Gym Iron Temple');
    expect(screen.getByRole('radio', { name: 'Squat' })).not.toBeChecked();
    await fill('Squat', '140', '5');
    expect(await screen.findByLabelText('Your set: 140 kg × 5. Estimated max 163.3 kg.')).toBeOnTheScreen();
  });

  it('closes with Cancel, or goes to the map when there is nothing to go back to, and with Done after logging', async () => {
    logBackend();
    await renderWithProviders(<LogLiftScreen gymId="g1" />);
    await screen.findByLabelText('Gym Iron Temple');

    await fireEvent.press(screen.getByRole('button', { name: 'Cancel' }));
    expect(router.back).toHaveBeenCalledTimes(1);
    jest.mocked(router.canGoBack).mockReturnValueOnce(false);
    await fireEvent.press(screen.getByRole('button', { name: 'Cancel' }));
    expect(router.replace).toHaveBeenCalledWith('/map');

    await waitFor(() => expect(screen.getByLabelText('Your body weight (kg)').props.value).toBe('82.5'));
    await fill('Squat', '140', '5');
    await fireEvent.press(screen.getByRole('button', { name: 'Log lift' }));
    await screen.findByText("You're 3rd at Iron Temple");
    await fireEvent.press(screen.getByRole('button', { name: 'Done' }));
    expect(router.back).toHaveBeenCalledTimes(2);
  });

  it('can change the gym it picked', async () => {
    logBackend();
    await renderWithProviders(<LogLiftScreen gymId="g1" />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Change gym' }));
    await fireEvent.changeText(screen.getByLabelText('Find your gym'), 'st');
    await fireEvent.press(await screen.findByRole('button', { name: 'Choose Steel Barn' }));

    expect(screen.getByLabelText('Gym Steel Barn')).toBeOnTheScreen();
  });
});

describe('LiftHistory', () => {
  const lift = (id: string, overrides: object = {}) => ({ ...LOGGED, id, ...overrides });

  it('lists lifts, pages, and deletes one only after confirming', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/users/sam_lifts/lifts': (request: Request) =>
        jsonResponse(
          200,
          new URL(request.url).searchParams.get('cursor')
            ? { lifts: [lift('l3', { liftType: 'BENCH', note: 'easy' })] }
            : { lifts: [lift('l1'), lift('l2', { verificationStatus: 'VERIFIED', gymName: undefined })], nextCursor: 'next' },
        ),
      'DELETE /api/v1/lifts/l1': () => new Response(null, { status: 204 }),
    });
    await renderWithProviders(<LiftHistory username="sam_lifts" unit="KG" canDelete />);

    expect(await screen.findAllByText('Squat 140 kg × 5')).toHaveLength(2);
    expect(screen.getByText(/✓ Verified/)).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Show more lifts' }));
    expect(await screen.findByText('easy')).toBeOnTheScreen();

    await fireEvent.press(screen.getAllByRole('button', { name: 'Delete Squat 140 kg × 5' })[0]!);
    await fireEvent.press(screen.getByRole('button', { name: 'Keep it' }));
    expect(requestTo(fetchMock, 'DELETE', '/api/v1/lifts/l1')).toBeUndefined();

    await fireEvent.press(screen.getAllByRole('button', { name: 'Delete Squat 140 kg × 5' })[0]!);
    await fireEvent.press(screen.getByRole('button', { name: 'Confirm delete Squat 140 kg × 5' }));
    await waitFor(() => expect(requestTo(fetchMock, 'DELETE', '/api/v1/lifts/l1')).toBeDefined());
  });

  it('has no delete buttons for someone else, and says when there are no lifts', async () => {
    mockApi({ 'GET /api/v1/users/kim/lifts': EMPTY_LIFTS });
    await renderWithProviders(<LiftHistory username="kim" unit="LB" canDelete={false} />);

    expect(await screen.findByText('No lifts logged yet.')).toBeOnTheScreen();
    expect(screen.queryByRole('button', { name: /Delete/ })).toBeNull();
  });

  it('shows a failed delete', async () => {
    mockApi({
      'GET /api/v1/users/sam_lifts/lifts': { lifts: [lift('l1')] },
      'DELETE /api/v1/lifts/l1': () => jsonResponse(404, { code: 'NOT_FOUND', status: 404, detail: 'Lift not found.' }),
    });
    await renderWithProviders(<LiftHistory username="sam_lifts" unit="KG" canDelete />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Delete Squat 140 kg × 5' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Confirm delete Squat 140 kg × 5' }));
    expect(await screen.findByText('Lift not found.')).toBeOnTheScreen();
  });
});

describe('PublicProfileScreen', () => {
  const KIM = publicProfile('kim', { displayName: 'Kim', bio: 'Pulls heavy.', division: 'WOMEN' });

  it('shows another lifter with stats and lifts', async () => {
    mockApi({
      'GET /api/v1/users/me': PROFILE,
      'GET /api/v1/users/kim/lift-stats': emptyStats('kim'),
      'GET /api/v1/users/kim/lifts': EMPTY_LIFTS,
      'GET /api/v1/users/kim/posts': EMPTY_POSTS,
      'GET /api/v1/users/kim': KIM,
    });
    await renderWithProviders(<PublicProfileScreen username="kim" />);

    expect(await screen.findByRole('header', { name: 'Kim' })).toBeOnTheScreen();
    expect(screen.getByText('Women')).toBeOnTheScreen();
    expect(screen.getByText('Pulls heavy.')).toBeOnTheScreen();
    expect(await screen.findByText('No gym records yet.')).toBeOnTheScreen();
    // The workout tracker is private: no Tracker button on anyone else's profile.
    expect(screen.queryByRole('button', { name: 'Tracker' })).toBeNull();
  });

  it('keeps a private profile private', async () => {
    mockApi({ 'GET /api/v1/users/me': PROFILE, 'GET /api/v1/users/kim': { ...KIM, isPrivate: true, bio: undefined, division: undefined } });
    await renderWithProviders(<PublicProfileScreen username="kim" />);

    expect(await screen.findByText(/This profile is private/)).toBeOnTheScreen();
    expect(screen.queryByText('Best lifts')).toBeNull();
  });

  it('says when the lifter does not exist, and retries other failures', async () => {
    mockApi({ 'GET /api/v1/users/me': PROFILE, 'GET /api/v1/users/ghost': () => jsonResponse(404, { code: 'NOT_FOUND', status: 404 }) });
    const view = await renderWithProviders(<PublicProfileScreen username="ghost" />);
    expect(await screen.findByText('This lifter is not available.')).toBeOnTheScreen();
    await view.unmount();

    let calls = 0;
    mockApi({
      'GET /api/v1/users/me': PROFILE,
      'GET /api/v1/users/kim/lift-stats': emptyStats('kim'),
      'GET /api/v1/users/kim/lifts': EMPTY_LIFTS,
      'GET /api/v1/users/kim/posts': EMPTY_POSTS,
      'GET /api/v1/users/kim': () => {
        calls += 1;
        return calls === 1 ? jsonResponse(500, { code: 'INTERNAL_ERROR', status: 500 }) : jsonResponse(200, KIM);
      },
    });
    await renderWithProviders(<PublicProfileScreen username="kim" />);
    await fireEvent.press(await screen.findByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('header', { name: 'Kim' })).toBeOnTheScreen();
  });
});
