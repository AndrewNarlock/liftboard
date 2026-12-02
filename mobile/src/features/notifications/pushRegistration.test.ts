import { renderHook } from '@testing-library/react-native';
import * as Notifications from 'expo-notifications';
import { Platform } from 'react-native';

import { mockApi, requestTo, requestsOf } from '@/test/api';

import { signOut } from '../auth/sessionManager';
import { useSessionStore } from '../auth/sessionStore';

import { registerForPushes, resetPushRegistrationForTests, unregisterForPushes, usePushRegistration } from './pushRegistration';

jest.mock('expo-constants', () => ({ expoConfig: { extra: { eas: { projectId: 'test-project' } } } }));

const notifications = jest.mocked(Notifications);
const NO_CONTENT = () => new Response(null, { status: 204 });

beforeEach(() => {
  jest.clearAllMocks();
  resetPushRegistrationForTests();
});

describe('registerForPushes', () => {
  it('does nothing when permission is refused', async () => {
    const fetchMock = mockApi({ 'POST /api/v1/notifications/devices': NO_CONTENT });
    expect(await registerForPushes()).toBeNull();
    expect(notifications.requestPermissionsAsync).not.toHaveBeenCalled();
    expect(requestsOf(fetchMock)).toEqual([]);
  });

  it('asks once when it may, and registers the token with the server', async () => {
    notifications.getPermissionsAsync.mockResolvedValueOnce({ granted: false, canAskAgain: true } as never);
    notifications.requestPermissionsAsync.mockResolvedValueOnce({ granted: true, canAskAgain: true } as never);
    const fetchMock = mockApi({ 'POST /api/v1/notifications/devices': NO_CONTENT });

    expect(await registerForPushes()).toBe('ExponentPushToken[test-token-123]');

    expect(notifications.getExpoPushTokenAsync).toHaveBeenCalledWith({ projectId: 'test-project' });
    const body = await requestTo(fetchMock, 'POST', '/api/v1/notifications/devices')!.json();
    expect(body).toEqual({ token: 'ExponentPushToken[test-token-123]', platform: Platform.OS === 'ios' ? 'IOS' : 'ANDROID' });
  });

  it('removes the token from the server again, once', async () => {
    notifications.getPermissionsAsync.mockResolvedValueOnce({ granted: true, canAskAgain: true } as never);
    const fetchMock = mockApi({
      'POST /api/v1/notifications/devices': NO_CONTENT,
      'DELETE /api/v1/notifications/devices': NO_CONTENT,
    });
    await registerForPushes();

    await unregisterForPushes();
    await unregisterForPushes();

    const deletes = requestsOf(fetchMock).filter((r) => r === 'DELETE /api/v1/notifications/devices');
    expect(deletes).toHaveLength(1);
    const request = requestTo(fetchMock, 'DELETE', '/api/v1/notifications/devices')!;
    expect(new URL(request.url).searchParams.get('token')).toBe('ExponentPushToken[test-token-123]');
  });

  it('ignores a failure to remove the token', async () => {
    notifications.getPermissionsAsync.mockResolvedValueOnce({ granted: true, canAskAgain: true } as never);
    mockApi({
      'POST /api/v1/notifications/devices': NO_CONTENT,
      'DELETE /api/v1/notifications/devices': () => new Response(null, { status: 500 }),
    });
    await registerForPushes();
    await expect(unregisterForPushes()).resolves.toBeUndefined();
  });

  it('creates the Android notification channel first', async () => {
    jest.replaceProperty(Platform, 'OS', 'android');
    notifications.getPermissionsAsync.mockResolvedValueOnce({ granted: true, canAskAgain: true } as never);
    const fetchMock = mockApi({ 'POST /api/v1/notifications/devices': NO_CONTENT });

    await registerForPushes();

    expect(notifications.setNotificationChannelAsync).toHaveBeenCalledWith('default', expect.objectContaining({ name: 'LiftBoard' }));
    expect((await requestTo(fetchMock, 'POST', '/api/v1/notifications/devices')!.json()).platform).toBe('ANDROID');
  });

  it('gives up without an EAS project id', async () => {
    const constants = jest.requireMock<{ expoConfig: { extra: { eas: { projectId?: string } } } }>('expo-constants');
    const saved = constants.expoConfig.extra.eas.projectId;
    constants.expoConfig.extra.eas.projectId = undefined;
    notifications.getPermissionsAsync.mockResolvedValueOnce({ granted: true, canAskAgain: true } as never);
    try {
      expect(await registerForPushes()).toBeNull();
      expect(notifications.getExpoPushTokenAsync).not.toHaveBeenCalled();
    } finally {
      constants.expoConfig.extra.eas.projectId = saved;
    }
  });

  it('registers once someone is signed in, and survives a failure', async () => {
    notifications.getPermissionsAsync.mockRejectedValueOnce(new Error('no native module'));
    await useSessionStore.getState().setSession({
      userId: 'u1',
      accessToken: 'a',
      accessTokenExpiresAt: new Date(Date.now() + 600_000).toISOString(),
      refreshToken: 'r',
      refreshTokenExpiresAt: new Date(Date.now() + 86_400_000).toISOString(),
    } as never);
    await renderHook(() => usePushRegistration());
    expect(notifications.getPermissionsAsync).toHaveBeenCalled();
    await useSessionStore.getState().clear();
  });

  it('signing out stops pushes to this device', async () => {
    notifications.getPermissionsAsync.mockResolvedValueOnce({ granted: true, canAskAgain: true } as never);
    const fetchMock = mockApi({
      'POST /api/v1/notifications/devices': NO_CONTENT,
      'DELETE /api/v1/notifications/devices': NO_CONTENT,
      'POST /api/v1/auth/logout': NO_CONTENT,
    });
    await registerForPushes();
    await useSessionStore.getState().clear();

    await signOut();

    expect(requestsOf(fetchMock)).toContain('DELETE /api/v1/notifications/devices');
  });
});
