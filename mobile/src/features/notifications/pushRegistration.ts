import Constants from 'expo-constants';
import * as Notifications from 'expo-notifications';
import { AndroidImportance } from 'expo-notifications';
import { useEffect } from 'react';
import { Platform } from 'react-native';

import { useSessionStore } from '../auth/sessionStore';

import { registerPushDevice, unregisterPushDevice } from './notificationsApi';

/** The token this device registered in this run of the app, so sign-out can remove it. */
let registeredToken: string | null = null;

/**
 * Asks for permission to show notifications (once; Android 13+ and iOS show a prompt), gets this
 * device's Expo push token and registers it with the server. Does nothing if permission is refused.
 *
 * Pushes go through Expo's free push service. On Android that needs the project's Firebase
 * credentials in EAS (see mobile/README.md); without them getting a token fails, which is caught
 * and only means no pushes.
 *
 * @returns the registered token, or `null` if pushes are not possible
 */
export async function registerForPushes(): Promise<string | null> {
  if (Platform.OS === 'android') {
    await Notifications.setNotificationChannelAsync('default', {
      name: 'LiftBoard',
      importance: AndroidImportance.DEFAULT,
    });
  }
  const existing = await Notifications.getPermissionsAsync();
  let granted = existing.granted;
  if (!granted && existing.canAskAgain) {
    granted = (await Notifications.requestPermissionsAsync()).granted;
  }
  if (!granted) {
    return null;
  }
  const projectId = (Constants.expoConfig?.extra?.eas as { projectId?: string } | undefined)?.projectId;
  if (!projectId) {
    return null;
  }
  const { data } = await Notifications.getExpoPushTokenAsync({ projectId });
  await registerPushDevice({ token: data, platform: Platform.OS === 'ios' ? 'IOS' : 'ANDROID' });
  registeredToken = data;
  return data;
}

/**
 * Tells the server to stop pushing to this device. Call before signing out; failures are ignored,
 * because the server also forgets tokens that stop working.
 */
export async function unregisterForPushes(): Promise<void> {
  const token = registeredToken;
  registeredToken = null;
  if (token) {
    try {
      await unregisterPushDevice(token);
    } catch {
      // Offline or already signed out: the token stops being used once it is reported as gone.
    }
  }
}

/** Registers for pushes whenever someone is signed in. Mount it once, in the signed-in layout. */
export function usePushRegistration(): void {
  const status = useSessionStore((s) => s.status);
  useEffect(() => {
    if (status === 'signedIn') {
      registerForPushes().catch(() => {
        // No Firebase credentials in this build, no network, or a simulator: the app works without pushes.
      });
    }
  }, [status]);
}

/** Forgets the registered token, for tests. */
export function resetPushRegistrationForTests(): void {
  registeredToken = null;
}
