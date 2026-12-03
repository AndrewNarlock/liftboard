import { focusManager, QueryClientProvider } from '@tanstack/react-query';
import * as Notifications from 'expo-notifications';
import { router, Stack } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { useEffect, useState } from 'react';
import { AppState, type AppStateStatus } from 'react-native';
import { SafeAreaProvider } from 'react-native-safe-area-context';

import { installAuthHooks } from '@/features/auth/sessionManager';
import { useSessionStore } from '@/features/auth/sessionStore';
import { notificationKeys } from '@/features/notifications/useNotifications';
import { createQueryClient } from '@/lib/queryClient';
import { useTheme, useThemePreference } from '@/theme';

/** The root of the app: providers shared by every screen, then the navigation stack. */
export default function RootLayout() {
  const [queryClient] = useState(createQueryClient);
  const { colors, isDark } = useTheme();

  // Connect the API client to the session, then load the saved session and theme from the keychain.
  useEffect(() => {
    installAuthHooks();
    void useSessionStore.getState().hydrate();
    void useThemePreference.getState().hydrate();
  }, []);

  // When the session ends (sign-out, expiry, deletion), drop cached data from the previous user.
  useEffect(
    () =>
      useSessionStore.subscribe((state, previous) => {
        if (previous.status === 'signedIn' && state.status === 'signedOut') {
          queryClient.clear();
        }
      }),
    [queryClient],
  );

  // Pushes: show them while the app is open, refresh the badge, and open the list when one is tapped.
  useEffect(() => {
    Notifications.setNotificationHandler({
      handleNotification: async () => ({
        shouldShowBanner: true,
        shouldShowList: true,
        shouldPlaySound: false,
        shouldSetBadge: false,
      }),
    });
    const received = Notifications.addNotificationReceivedListener(() => {
      void queryClient.invalidateQueries({ queryKey: notificationKeys.all });
    });
    const tapped = Notifications.addNotificationResponseReceivedListener(() => {
      if (useSessionStore.getState().status === 'signedIn') {
        router.push('/notifications');
      }
    });
    return () => {
      received.remove();
      tapped.remove();
    };
  }, [queryClient]);

  // Tell the query cache when the app returns to the foreground, so stale data is refreshed.
  useEffect(() => {
    const subscription = AppState.addEventListener('change', (status: AppStateStatus) => {
      focusManager.setFocused(status === 'active');
    });
    return () => subscription.remove();
  }, []);

  return (
    <SafeAreaProvider>
      <QueryClientProvider client={queryClient}>
        <StatusBar style={isDark ? 'light' : 'dark'} />
        <Stack screenOptions={{ headerShown: false, contentStyle: { backgroundColor: colors.background } }} />
      </QueryClientProvider>
    </SafeAreaProvider>
  );
}
