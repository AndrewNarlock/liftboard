import { fireEvent, screen, waitFor } from '@testing-library/react-native';
import { router } from 'expo-router';
import * as Sharing from 'expo-sharing';
import { Alert } from 'react-native';

import { mockApi } from '@/test/api';
import { EMPTY_LIFTS, EMPTY_POSTS, emptyStats } from '@/test/fixtures';
import { createTestQueryClient, jsonResponse, mockFetch, renderWithProviders } from '@/test/render';

import { useThemePreference } from '@/theme';

import { useSessionStore } from '../auth/sessionStore';
import { shareMyData } from './dataExport';
import { EditProfileScreen } from './EditProfileScreen';
import { ProfileScreen } from './ProfileScreen';
import { SettingsScreen } from './SettingsScreen';

jest.mock('expo-sharing', () => ({
  isAvailableAsync: jest.fn(async () => true),
  shareAsync: jest.fn(async () => undefined),
}));

const mockFiles: { name: string; content?: string; deleted: boolean }[] = [];
jest.mock('expo-file-system', () => ({
  Paths: { cache: 'file:///cache' },
  File: class {
    record: { name: string; content?: string; deleted: boolean };
    constructor(_dir: string, name: string) {
      this.record = { name, deleted: false };
      mockFiles.push(this.record);
    }
    get exists() {
      return false;
    }
    get uri() {
      return `file:///cache/${this.record.name}`;
    }
    create() {}
    write(content: string) {
      this.record.content = content;
    }
    delete() {
      this.record.deleted = true;
    }
  },
}));

const PROFILE = {
  id: 'u1',
  email: 'sam@example.com',
  username: 'sam_lifts',
  displayName: 'Sam',
  bio: 'Squats daily.',
  birthDate: '1995-03-05',
  division: 'WOMEN',
  heightCm: 170,
  bodyWeightKg: 63.5,
  bodyWeightRecordedAt: '2026-11-20T08:00:00Z',
  unitPreference: 'KG',
  profileVisibility: 'PUBLIC',
  hideBodyStats: false,
  showOnLeaderboards: true,
  createdAt: '2026-11-01T00:00:00Z',
};

function route(request: Request) {
  return `${request.method} ${new URL(request.url).pathname}`;
}

/** The profile screen's backend: the profile, plus empty lift stats and history. */
function profileBackend(profile: object) {
  return mockApi({
    'GET /api/v1/users/me': profile,
    'GET /api/v1/users/*/lift-stats': emptyStats(),
    'GET /api/v1/users/*/lifts': EMPTY_LIFTS,
    'GET /api/v1/users/*/posts': EMPTY_POSTS,
  });
}

async function bodyOf(request: Request) {
  return JSON.parse(await request.text());
}

beforeEach(async () => {
  jest.clearAllMocks();
  mockFiles.length = 0;
  await useSessionStore.getState().setSession({
    userId: 'u1',
    tokenType: 'Bearer',
    accessToken: 'a',
    accessTokenExpiresAt: '2099-01-01T00:00:00Z',
    refreshToken: 'r',
    refreshTokenExpiresAt: '2099-01-01T00:00:00Z',
  });
});

describe('ProfileScreen', () => {
  it('shows the profile with the weight in the chosen unit', async () => {
    profileBackend({ ...PROFILE, unitPreference: 'LB' });
    await renderWithProviders(<ProfileScreen />);

    expect(await screen.findByText('Sam')).toBeOnTheScreen();
    expect(await screen.findAllByText('No lifts logged yet.')).toHaveLength(2);
    expect(screen.getByText('@sam_lifts')).toBeOnTheScreen();
    expect(screen.getByText('Women')).toBeOnTheScreen();
    expect(screen.getByText('140 lb')).toBeOnTheScreen();
    expect(screen.getByLabelText('Sam has no profile picture')).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Edit profile' }));
    expect(router.push).toHaveBeenCalledWith('/edit-profile');
    await fireEvent.press(screen.getByRole('button', { name: 'Log a lift' }));
    expect(router.push).toHaveBeenCalledWith('/lifts/new');
    await fireEvent.press(screen.getByRole('button', { name: 'Settings' }));
    expect(router.push).toHaveBeenCalledWith('/settings');
    await fireEvent.press(screen.getByRole('button', { name: 'Find lifters' }));
    expect(router.push).toHaveBeenCalledWith('/people/search');
  });

  it('opens the workout tracker from the Tracker button', async () => {
    profileBackend(PROFILE);
    await renderWithProviders(<ProfileScreen />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Tracker' }));
    expect(router.navigate).toHaveBeenCalledWith('/routines');
  });

  it('switches between lifts and posts, and shows follow requests', async () => {
    profileBackend({ ...PROFILE, pendingFollowRequests: 2 });
    await renderWithProviders(<ProfileScreen />);

    expect(await screen.findByRole('header', { name: 'Recent lifts' })).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('radio', { name: 'Posts' }));
    expect(await screen.findByText('No posts yet.')).toBeOnTheScreen();
    expect(screen.queryByRole('header', { name: 'Recent lifts' })).toBeNull();

    await fireEvent.press(screen.getByRole('button', { name: 'Follow requests (2)' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/people/[kind]', params: { kind: 'requests' } });
  });

  it('offers a retry when loading fails', async () => {
    const fetchMock = mockFetch(async () => {
      throw new TypeError('offline');
    });
    await renderWithProviders(<ProfileScreen />);

    expect(await screen.findByText("Can't reach LiftBoard. Check your connection and try again.")).toBeOnTheScreen();
    fetchMock.mockRestore();
    profileBackend(PROFILE);
    await fireEvent.press(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText('Sam')).toBeOnTheScreen();
  });

  it('shows the default picture and offers no way to change it while profile pictures are off', async () => {
    profileBackend(PROFILE);
    await renderWithProviders(<ProfileScreen />);

    expect(await screen.findByLabelText('Sam has no profile picture')).toBeOnTheScreen();
    expect(screen.queryByRole('button', { name: 'Change profile picture' })).toBeNull();
  });
});

describe('EditProfileScreen', () => {
  it('saves changes and converts a weight typed in pounds to kilograms', async () => {
    const requests: { route: string; body: unknown }[] = [];
    mockFetch(async (request) => {
      if (request.method !== 'GET') {
        requests.push({ route: route(request), body: await bodyOf(request) });
      }
      return route(request) === 'POST /api/v1/users/me/body-weight'
        ? jsonResponse(201, { weightKg: 81.65, recordedAt: '2026-11-22T00:00:00Z' })
        : jsonResponse(200, { ...PROFILE, unitPreference: 'LB' });
    });
    await renderWithProviders(<EditProfileScreen />);

    await fireEvent.changeText(await screen.findByLabelText('Display name'), 'Sammy');
    await fireEvent.changeText(screen.getByLabelText('Body weight (lb)'), '180');
    await fireEvent.press(screen.getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(router.back).toHaveBeenCalled());
    expect(requests[0]).toEqual({ route: 'POST /api/v1/users/me/body-weight', body: { weightKg: 81.65 } });
    expect(requests[1]?.route).toBe('PATCH /api/v1/users/me');
    expect(requests[1]?.body).toMatchObject({ displayName: 'Sammy', heightCm: 170, division: 'WOMEN' });
  });

  it('checks height and weight before saving', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, PROFILE));
    await renderWithProviders(<EditProfileScreen />);

    await fireEvent.changeText(await screen.findByLabelText('Height (cm)'), '400');
    await fireEvent.changeText(screen.getByLabelText('Body weight (kg)'), '5');
    await fireEvent.press(screen.getByRole('button', { name: 'Save' }));

    expect(screen.getByText('Enter your height in centimetres, 100 to 250.')).toBeOnTheScreen();
    expect(screen.getByText('Enter a weight between 25 kg and 350 kg.')).toBeOnTheScreen();
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });
});

describe('SettingsScreen', () => {
  it('saves a setting as soon as it changes', async () => {
    const patches: unknown[] = [];
    let current = { ...PROFILE };
    mockFetch(async (request) => {
      if (request.method === 'PATCH') {
        const body = await bodyOf(request);
        patches.push(body);
        current = { ...current, ...body };
      }
      return jsonResponse(200, current);
    });
    await renderWithProviders(<SettingsScreen />);

    await fireEvent.press(await screen.findByRole('radio', { name: 'Pounds' }));
    await fireEvent(screen.getByLabelText('Show me on gym leaderboards'), 'valueChange', false);
    await fireEvent(screen.getByLabelText('Hide my age group and weight class'), 'valueChange', true);

    await waitFor(() => expect(patches).toEqual([{ unitPreference: 'LB' }, { showOnLeaderboards: false }, { hideBodyStats: true }]));
    expect(screen.getByRole('radio', { name: 'Pounds' })).toBeChecked();
  });

  it('changes the theme on this phone only, and opens blocked lifters and push settings', async () => {
    useThemePreference.setState({ preference: 'system' });
    const fetchMock = mockFetch(async () => jsonResponse(200, PROFILE));
    await renderWithProviders(<SettingsScreen />);

    expect(await screen.findByRole('radio', { name: 'System' })).toBeChecked();
    await fireEvent.press(screen.getByRole('radio', { name: 'Dark' }));

    expect(screen.getByRole('radio', { name: 'Dark' })).toBeChecked();
    expect(useThemePreference.getState().preference).toBe('dark');
    expect(fetchMock.mock.calls.every(([request]) => (request as Request).method === 'GET')).toBe(true);

    await fireEvent.press(screen.getByRole('button', { name: 'Blocked lifters' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/people/[kind]', params: { kind: 'blocked' } });
    await fireEvent.press(screen.getByRole('button', { name: 'Push notifications' }));
    expect(router.push).toHaveBeenCalledWith('/notification-settings');
    useThemePreference.setState({ preference: 'system' });
  });

  it('deletes the account only after confirmation, then signs out', async () => {
    const alert = jest.spyOn(Alert, 'alert');
    const fetchMock = mockFetch(async (request) =>
      request.method === 'DELETE' ? new Response(null, { status: 204 }) : jsonResponse(200, PROFILE),
    );
    await renderWithProviders(<SettingsScreen />, createTestQueryClient());

    await fireEvent.press(await screen.findByRole('button', { name: 'Delete account' }));
    expect(fetchMock).toHaveBeenCalledTimes(1);
    const buttons = alert.mock.calls[0]?.[2] ?? [];
    const destructive = buttons.find((b) => b.style === 'destructive');
    destructive?.onPress?.();

    await waitFor(() => expect(useSessionStore.getState().status).toBe('signedOut'));
    expect(fetchMock.mock.calls.map((c) => route(c[0] as Request))).toContain('DELETE /api/v1/users/me');
  });

  it('logs out on this device', async () => {
    mockFetch(async (request) =>
      route(request) === 'POST /api/v1/auth/logout' ? new Response(null, { status: 204 }) : jsonResponse(200, PROFILE),
    );
    await renderWithProviders(<SettingsScreen />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Log out' }));

    await waitFor(() => expect(useSessionStore.getState().status).toBe('signedOut'));
  });

  it('downloads my data and signs out on all devices', async () => {
    const routes: string[] = [];
    mockFetch(async (request) => {
      routes.push(route(request));
      if (route(request) === 'GET /api/v1/users/me/export') {
        return jsonResponse(200, { generatedAt: '2026-11-22T00:00:00Z', profile: PROFILE, bodyWeight: [], other: {} });
      }
      return request.method === 'POST' ? new Response(null, { status: 204 }) : jsonResponse(200, PROFILE);
    });
    await renderWithProviders(<SettingsScreen />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Download my data' }));
    await waitFor(() => expect(Sharing.shareAsync).toHaveBeenCalled());
    await fireEvent.press(screen.getByRole('button', { name: 'Log out on all devices' }));

    await waitFor(() => expect(useSessionStore.getState().status).toBe('signedOut'));
    expect(routes).toContain('POST /api/v1/auth/logout-all');
  });

  it('shows a failed save', async () => {
    mockFetch(async (request) =>
      request.method === 'PATCH'
        ? jsonResponse(500, { code: 'INTERNAL_ERROR', status: 500, detail: 'x' })
        : jsonResponse(200, PROFILE),
    );
    await renderWithProviders(<SettingsScreen />);

    await fireEvent.press(await screen.findByRole('radio', { name: 'Followers only' }));

    expect(await screen.findByText('Something went wrong on our side. Please try again.')).toBeOnTheScreen();
  });

  it('opens the server status screen', async () => {
    mockFetch(async () => jsonResponse(200, PROFILE));
    await renderWithProviders(<SettingsScreen />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Server status' }));

    expect(router.push).toHaveBeenCalledWith('/status');
  });
});

describe('data export', () => {
  it('writes the export to a temporary file, shares it, then deletes it', async () => {
    mockFetch(async () => jsonResponse(200, { generatedAt: '2026-11-22T00:00:00Z', profile: PROFILE, bodyWeight: [], other: {} }));

    await shareMyData(new Date('2026-11-22T10:00:00Z'));

    expect(Sharing.shareAsync).toHaveBeenCalledWith('file:///cache/liftboard-data-2026-11-22.json', expect.objectContaining({ mimeType: 'application/json' }));
    expect(mockFiles[0]?.content).toContain('"email": "sam@example.com"');
    expect(mockFiles[0]?.deleted).toBe(true);
  });

  it('refuses when sharing is unavailable', async () => {
    (Sharing.isAvailableAsync as jest.Mock).mockResolvedValueOnce(false);
    await expect(shareMyData()).rejects.toThrow('Sharing is not available');
  });
});
