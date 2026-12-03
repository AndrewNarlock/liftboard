import { fireEvent, screen, waitFor } from '@testing-library/react-native';
import * as Location from 'expo-location';
import { router } from 'expo-router';

import { mockApi, requestTo, type RouteAnswer } from '@/test/api';
import { BOARD_OPTIONS, board, boardRow, EMPTY_RECORDS, emptyBeatThis } from '@/test/fixtures';
import { jsonResponse, mockFetch, renderWithProviders } from '@/test/render';

import { GymDetailScreen } from './GymDetailScreen';
import type { GymMapProps } from './GymMap';
import { GymSearchScreen } from './GymSearchScreen';
import { MapScreen } from './MapScreen';
import { ReportGymScreen } from './ReportGymScreen';
import { SuggestGymScreen } from './SuggestGymScreen';

jest.mock('expo-location', () => ({
  Accuracy: { Balanced: 3 },
  requestForegroundPermissionsAsync: jest.fn(),
  getForegroundPermissionsAsync: jest.fn(),
  getLastKnownPositionAsync: jest.fn(),
  getCurrentPositionAsync: jest.fn(),
}));

// The real map needs native code. This stand-in reports a visible area as soon as it mounts, shows
// one button per gym pin, and gives the screen the same handle as the real map.
const mockFlyTo = jest.fn();
const mockMap: { props: GymMapProps | null } = { props: null };
jest.mock('./GymMap', () => {
  const { useEffect, useImperativeHandle } = jest.requireActual<typeof import('react')>('react');
  const { Pressable, Text, View } = jest.requireActual<typeof import('react-native')>('react-native');
  return {
    GymMap: (props: GymMapProps) => {
      mockMap.props = props;
      useImperativeHandle(props.ref, () => ({ flyTo: mockFlyTo, center: () => ({ latitude: 47.3, longitude: -122.6 }) }));
      useEffect(() => {
        props.onAreaChange({ west: -122.7, south: 47.1, east: -122.4, north: 47.4 });
        // eslint-disable-next-line react-hooks/exhaustive-deps
      }, []);
      return (
        <View>
          {props.gyms.map((gym) => (
            <Pressable key={gym.id} accessibilityRole="button" accessibilityLabel={`Pin ${gym.name}`} onPress={() => props.onGymPress(gym.id)}>
              <Text>{gym.name}</Text>
            </Pressable>
          ))}
        </View>
      );
    },
  };
});

const location = jest.mocked(Location);
const IRON = { id: 'g1', name: 'Iron Temple', address: '1 Main St, Tacoma', latitude: 47.25, longitude: -122.45 };
const STEEL = { id: 'g2', name: 'Steel Barn', latitude: 47.26, longitude: -122.46 };
const PROFILE = { id: 'u1', username: 'sam', unitPreference: 'LB' };

const SQUAT_RECORD = {
  liftType: 'SQUAT',
  tier: 'UNVERIFIED',
  lifter: { username: 'jo', displayName: 'Jo' },
  e1rmKg: 183.7,
  weightKg: 183.7,
  reps: 1,
  achievedAt: '2026-11-20T10:00:00Z',
};

/** The map's backend: gyms in the area, the profile, and a gym's records. */
function mapBackend(area: object, records: object = EMPTY_RECORDS) {
  return mockApi({ 'GET /api/v1/gyms': area, 'GET /api/v1/users/me': PROFILE, 'GET /api/v1/gyms/*/records': records });
}

/** A gym page's backend: the gym, its records, board, card and filter options. */
function gymPageBackend(gym: RouteAnswer) {
  return mockApi({
    'GET /api/v1/users/me': PROFILE,
    'GET /api/v1/gyms/*/records': { records: [SQUAT_RECORD] },
    'GET /api/v1/gyms/*/leaderboard': board([boardRow(1, 'jo')]),
    'GET /api/v1/gyms/*/leaderboard/beat-this': emptyBeatThis(),
    'GET /api/v1/leaderboard/options': BOARD_OPTIONS,
    'GET /api/v1/gyms/*': gym,
  });
}

function path(request: Request): string {
  return new URL(request.url).pathname;
}

beforeEach(() => {
  jest.clearAllMocks();
  mockMap.props = null;
  location.requestForegroundPermissionsAsync.mockResolvedValue({ granted: true } as never);
  location.getForegroundPermissionsAsync.mockResolvedValue({ granted: false } as never);
  location.getLastKnownPositionAsync.mockResolvedValue({ coords: { latitude: 47.24, longitude: -122.44 } } as never);
});

describe('MapScreen', () => {
  it('centres on the user and shows the gyms in view', async () => {
    const fetchMock = mapBackend({ gyms: [IRON, STEEL], truncated: false });

    await renderWithProviders(<MapScreen />);

    expect(await screen.findByRole('button', { name: 'Pin Iron Temple' })).toBeOnTheScreen();
    await waitFor(() => expect(mockFlyTo).toHaveBeenCalledWith({ latitude: 47.24, longitude: -122.44 }, 13));
    expect(mockMap.props?.showUserLocation).toBe(true);
    const url = new URL(requestTo(fetchMock, 'GET', '/api/v1/gyms')!.url);
    expect(url.searchParams.get('bbox')).toBe('-122.7,47.1,-122.4,47.4');
  });

  it('recentres on the user from the location button', async () => {
    mapBackend({ gyms: [IRON], truncated: false });
    await renderWithProviders(<MapScreen />);
    await waitFor(() => expect(mockFlyTo).toHaveBeenCalledTimes(1));

    await fireEvent.press(screen.getByRole('button', { name: 'Show my location' }));

    await waitFor(() => expect(mockFlyTo).toHaveBeenCalledTimes(2));
    expect(mockFlyTo).toHaveBeenLastCalledWith({ latitude: 47.24, longitude: -122.44 }, 13);
  });

  it('opens a panel for a tapped gym with its records, which leads to the gym or to logging a lift', async () => {
    mapBackend({ gyms: [IRON], truncated: false }, { records: [SQUAT_RECORD] });
    await renderWithProviders(<MapScreen />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Pin Iron Temple' }));

    expect(screen.getByRole('header', { name: 'Iron Temple' })).toBeOnTheScreen();
    expect(mockMap.props?.selectedGymId).toBe('g1');
    expect(screen.getByText('1 Main St, Tacoma')).toBeOnTheScreen();
    expect(await screen.findByLabelText('Squat: 405 lb × 1 by Jo, unverified')).toBeOnTheScreen();
    expect(screen.getByText('405 lb')).toBeOnTheScreen();
    expect(screen.getByLabelText('Bench: no record yet')).toBeOnTheScreen();
    expect(screen.queryByRole('button', { name: 'Missing a gym? Suggest one here' })).toBeNull();
    await fireEvent.press(screen.getByRole('button', { name: 'Open board' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/gyms/[id]', params: { id: 'g1' } });
    await fireEvent.press(screen.getByRole('button', { name: 'Log a lift' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/lifts/new', params: { gymId: 'g1' } });

    await fireEvent.press(screen.getByRole('button', { name: 'Close' }));
    expect(screen.queryByRole('header', { name: 'Iron Temple' })).toBeNull();
    expect(mockMap.props?.selectedGymId).toBeNull();
  });

  it('calls my own records "You"', async () => {
    mapBackend({ gyms: [IRON], truncated: false }, { records: [{ ...SQUAT_RECORD, lifter: { username: 'sam' } }] });
    await renderWithProviders(<MapScreen />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Pin Iron Temple' }));

    expect(await screen.findByLabelText('Squat: 405 lb × 1 by You, unverified')).toBeOnTheScreen();
  });

  it('works without location and points to search', async () => {
    location.requestForegroundPermissionsAsync.mockResolvedValue({ granted: false } as never);
    mockFetch(async () => jsonResponse(200, { gyms: [IRON], truncated: false }));

    await renderWithProviders(<MapScreen />);

    expect(await screen.findByText(/Location is off/)).toBeOnTheScreen();
    expect(mockFlyTo).not.toHaveBeenCalled();
    expect(mockMap.props?.showUserLocation).toBe(false);
    await fireEvent.press(screen.getByRole('search', { name: 'Find a gym' }));
    expect(router.push).toHaveBeenCalledWith('/gyms/search');

    // The location button asks again, and stays put while location is off.
    await fireEvent.press(screen.getByRole('button', { name: 'Show my location' }));
    await waitFor(() => expect(location.requestForegroundPermissionsAsync).toHaveBeenCalledTimes(2));
    expect(mockFlyTo).not.toHaveBeenCalled();
  });

  it('asks the user to zoom in when the area has too many gyms', async () => {
    mockFetch(async () => jsonResponse(200, { gyms: [IRON], truncated: true }));

    await renderWithProviders(<MapScreen />);

    expect(await screen.findByText('Zoom in to see every gym in this area.')).toBeOnTheScreen();
  });

  it('offers to suggest a gym where there are none', async () => {
    mockFetch(async () => jsonResponse(200, { gyms: [], truncated: false }));
    await renderWithProviders(<MapScreen />);

    expect(await screen.findByText('No gyms here yet.')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Suggest a gym' }));

    expect(router.push).toHaveBeenCalledWith({
      pathname: '/gyms/suggest',
      params: { latitude: '47.3', longitude: '-122.6' },
    });
  });

  it('shows a failed load and retries it', async () => {
    let calls = 0;
    mockApi({
      'GET /api/v1/users/me': PROFILE,
      'GET /api/v1/gyms': () => {
        calls += 1;
        return calls === 1 ? jsonResponse(503, { code: 'SERVICE_UNAVAILABLE', status: 503 }) : jsonResponse(200, { gyms: [IRON], truncated: false });
      },
    });
    await renderWithProviders(<MapScreen />);

    expect(await screen.findByText('Could not load gyms here.')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Try again' }));

    expect(await screen.findByRole('button', { name: 'Pin Iron Temple' })).toBeOnTheScreen();
  });

  it('suggests a gym at the middle of the map', async () => {
    mockFetch(async () => jsonResponse(200, { gyms: [IRON], truncated: false }));
    await renderWithProviders(<MapScreen />);
    await screen.findByRole('button', { name: 'Pin Iron Temple' });

    await fireEvent.press(screen.getByRole('button', { name: 'Missing a gym? Suggest one here' }));

    expect(router.push).toHaveBeenCalledWith({ pathname: '/gyms/suggest', params: { latitude: '47.3', longitude: '-122.6' } });
  });
});

describe('GymSearchScreen', () => {
  function searchBackend(gyms: unknown[], status = 200) {
    return mockFetch(async (request) => {
      if (path(request) === '/api/v1/users/me') {
        return jsonResponse(200, PROFILE);
      }
      return status === 200 ? jsonResponse(200, { gyms }) : jsonResponse(status, { code: 'INTERNAL_ERROR', status });
    });
  }

  it('waits for two letters, then lists matches with distances in the user’s units', async () => {
    location.getForegroundPermissionsAsync.mockResolvedValue({ granted: true } as never);
    const fetchMock = searchBackend([{ ...IRON, distanceMeters: 2414 }, STEEL]);
    await renderWithProviders(<GymSearchScreen />);

    expect(screen.getByText('Type at least 2 letters.')).toBeOnTheScreen();
    await fireEvent.changeText(screen.getByLabelText('Gym name or address'), 'ir');

    expect(await screen.findByRole('button', { name: 'Iron Temple, 1 Main St, Tacoma, 1.5 mi away' })).toBeOnTheScreen();
    expect(screen.getByRole('button', { name: 'Steel Barn' })).toBeOnTheScreen();
    const search = fetchMock.mock.calls.map((c) => c[0] as Request).find((r) => path(r) === '/api/v1/gyms/search');
    expect(new URL(search!.url).searchParams.get('latitude')).toBe('47.24');
  });

  it('opens a result', async () => {
    searchBackend([IRON]);
    await renderWithProviders(<GymSearchScreen />);
    await fireEvent.changeText(screen.getByLabelText('Gym name or address'), 'iron');

    await fireEvent.press(await screen.findByRole('button', { name: /Iron Temple/ }));

    expect(router.push).toHaveBeenCalledWith({ pathname: '/gyms/[id]', params: { id: 'g1' } });
  });

  it('says when nothing matches', async () => {
    searchBackend([]);
    await renderWithProviders(<GymSearchScreen />);

    await fireEvent.changeText(screen.getByLabelText('Gym name or address'), 'zzz');

    expect(await screen.findByText('No gyms match “zzz”.')).toBeOnTheScreen();
  });

  it('shows a failed search with a retry', async () => {
    searchBackend([], 500);
    await renderWithProviders(<GymSearchScreen />);

    await fireEvent.changeText(screen.getByLabelText('Gym name or address'), 'iron');

    expect(await screen.findByText('Something went wrong on our side. Please try again.')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Try again' }));
  });
});

describe('GymDetailScreen', () => {
  it('shows the gym, its board, its attribution, and a menu to post about it or report it', async () => {
    gymPageBackend({ ...IRON, status: 'ACTIVE', source: 'OSM' });
    await renderWithProviders(<GymDetailScreen id="g1" />);

    expect(await screen.findByRole('header', { name: 'Iron Temple' })).toBeOnTheScreen();
    expect(await screen.findByRole('button', { name: 'First place: jo, 418.9 lb, × 1' })).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Log a lift here' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/lifts/new', params: { gymId: 'g1', liftType: 'SQUAT' } });
    expect(screen.getByText('1 Main St, Tacoma')).toBeOnTheScreen();
    expect(screen.getByText('Gym data © OpenStreetMap contributors')).toBeOnTheScreen();
    expect(screen.queryByText(/marked as closed/)).toBeNull();

    await fireEvent.press(screen.getByRole('button', { name: 'More options' }));
    await fireEvent.press(screen.getByRole('menuitem', { name: 'Post about this gym' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/posts/new', params: { gymId: 'g1' } });
    await fireEvent.press(screen.getByRole('button', { name: 'More options' }));
    await fireEvent.press(screen.getByRole('menuitem', { name: 'Report a problem' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/gyms/[id]/report', params: { id: 'g1' } });
  });

  it('logs a total-board lift without picking a lift for the lifter', async () => {
    gymPageBackend({ ...IRON, status: 'ACTIVE', source: 'OSM' });
    await renderWithProviders(<GymDetailScreen id="g1" />);

    await fireEvent.press(await screen.findByRole('radio', { name: 'Total' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Log a lift here' }));

    expect(router.push).toHaveBeenCalledWith({ pathname: '/lifts/new', params: { gymId: 'g1' } });
  });

  it('says when a gym is closed', async () => {
    gymPageBackend({ ...STEEL, status: 'CLOSED', source: 'USER' });
    await renderWithProviders(<GymDetailScreen id="g2" />);

    expect(await screen.findByText(/marked as closed/)).toBeOnTheScreen();
    expect(screen.queryByRole('button', { name: 'Log a lift here' })).toBeNull();
    expect(screen.queryByText(/OpenStreetMap/)).toBeNull();
    await fireEvent.press(screen.getByRole('button', { name: 'More options' }));
    expect(screen.queryByRole('menuitem', { name: 'Post about this gym' })).toBeNull();
    expect(screen.getByRole('menuitem', { name: 'Report a problem' })).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Close menu' }));
    expect(screen.queryByRole('menuitem', { name: 'Report a problem' })).toBeNull();
  });

  it('says when the gym does not exist', async () => {
    mockFetch(async () => jsonResponse(404, { code: 'NOT_FOUND', status: 404, detail: 'Gym not found.' }));
    await renderWithProviders(<GymDetailScreen id="nope" />);

    expect(await screen.findByText('This gym does not exist.')).toBeOnTheScreen();
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull();
  });

  it('retries after a failure', async () => {
    let calls = 0;
    gymPageBackend(() => {
      calls += 1;
      return calls === 1 ? jsonResponse(500, { code: 'INTERNAL_ERROR', status: 500 }) : jsonResponse(200, { ...IRON, status: 'ACTIVE', source: 'OSM' });
    });
    await renderWithProviders(<GymDetailScreen id="g1" />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Try again' }));

    expect(await screen.findByRole('header', { name: 'Iron Temple' })).toBeOnTheScreen();
  });
});

describe('ReportGymScreen', () => {
  it('needs a reason, then sends it with the note', async () => {
    const fetchMock = mockFetch(async () => new Response(null, { status: 202 }));
    await renderWithProviders(<ReportGymScreen id="g1" />);

    await fireEvent.press(screen.getByRole('button', { name: 'Send report' }));
    expect(screen.getByText('Choose what is wrong.')).toBeOnTheScreen();
    expect(fetchMock).not.toHaveBeenCalled();

    await fireEvent.press(screen.getByRole('radio', { name: 'It has closed' }));
    await fireEvent.changeText(screen.getByLabelText('Details (optional)'), '  Sign on the door  ');
    await fireEvent.press(screen.getByRole('button', { name: 'Send report' }));

    expect(await screen.findByText('Thanks for the report')).toBeOnTheScreen();
    const request = fetchMock.mock.calls[0]?.[0] as Request;
    expect(path(request)).toBe('/api/v1/gyms/g1/reports');
    expect(await request.json()).toEqual({ reason: 'CLOSED', note: 'Sign on the door' });
    await fireEvent.press(screen.getByRole('button', { name: 'Done' }));
    expect(router.back).toHaveBeenCalled();
  });

  it('sends a reason alone and shows a failure', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(429, { code: 'RATE_LIMITED', status: 429 }));
    await renderWithProviders(<ReportGymScreen id="g1" />);

    await fireEvent.press(screen.getByRole('radio', { name: 'Nobody lifts here' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Send report' }));

    expect(await screen.findByText('Too many attempts. Please wait a moment and try again.')).toBeOnTheScreen();
    expect(await (fetchMock.mock.calls[0]?.[0] as Request).json()).toEqual({ reason: 'NOT_A_GYM' });
  });
});

describe('SuggestGymScreen', () => {
  const position = { latitude: 47.3, longitude: -122.6 };

  it('sends the gym at the map position', async () => {
    const fetchMock = mockFetch(async () =>
      jsonResponse(201, { id: 's1', kind: 'NEW_GYM', status: 'PENDING', createdAt: '2026-11-25T00:00:00Z' }),
    );
    await renderWithProviders(<SuggestGymScreen position={position} />);

    await fireEvent.changeText(screen.getByLabelText('Gym name'), ' Garage Gym ');
    await fireEvent.changeText(screen.getByLabelText('Address (optional)'), '12 Elm St');
    await fireEvent.press(screen.getByRole('button', { name: 'Send suggestion' }));

    expect(await screen.findByText('A moderator will check “Garage Gym” and add it to the map.')).toBeOnTheScreen();
    expect(await (fetchMock.mock.calls[0]?.[0] as Request).json()).toEqual({
      name: 'Garage Gym',
      address: '12 Elm St',
      latitude: 47.3,
      longitude: -122.6,
    });
    await fireEvent.press(screen.getByRole('button', { name: 'Done' }));
    expect(router.back).toHaveBeenCalled();
  });

  it('needs a name', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(201, {}));
    await renderWithProviders(<SuggestGymScreen position={position} />);

    await fireEvent.press(screen.getByRole('button', { name: 'Send suggestion' }));

    expect(screen.getByText('Enter the gym’s name.')).toBeOnTheScreen();
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('shows the server’s field errors and other failures', async () => {
    let calls = 0;
    mockFetch(async () => {
      calls += 1;
      return calls === 1
        ? jsonResponse(400, { code: 'VALIDATION_FAILED', status: 400, errors: [{ field: 'note', message: 'note must be at most 500 characters' }] })
        : jsonResponse(500, { code: 'INTERNAL_ERROR', status: 500 });
    });
    await renderWithProviders(<SuggestGymScreen position={position} />);
    await fireEvent.changeText(screen.getByLabelText('Gym name'), 'Gym');

    await fireEvent.press(screen.getByRole('button', { name: 'Send suggestion' }));
    expect(await screen.findByText('Note must be at most 500 characters.')).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Send suggestion' }));
    expect(await screen.findByText('Something went wrong on our side. Please try again.')).toBeOnTheScreen();
  });

  it('explains how to suggest when opened without a position', async () => {
    await renderWithProviders(<SuggestGymScreen position={null} />);

    expect(screen.getByText(/move the map so the gym is in the middle/)).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Back' }));
    expect(router.back).toHaveBeenCalled();
  });
});
