import { focusManager, QueryClientProvider } from '@tanstack/react-query';
import { Stack } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { useEffect, useState } from 'react';
import { AppState, type AppStateStatus } from 'react-native';
import { SafeAreaProvider } from 'react-native-safe-area-context';

import { installAuthHooks } from '@/features/auth/sessionManager';
import { useSessionStore } from '@/features/auth/sessionStore';
import { createQueryClient } from '@/lib/queryClient';
import { useTheme } from '@/theme';

/** The root of the app: providers shared by every screen, then the navigation stack. */
export default function RootLayout() {
  const [queryClient] = useState(createQueryClient);
  const { colors } = useTheme();

  // Connect the API client to the session and load the saved session from the keychain.
  useEffect(() => {
    installAuthHooks();
    void useSessionStore.getState().hydrate();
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
        <StatusBar style="auto" />
        <Stack screenOptions={{ headerShown: false, contentStyle: { backgroundColor: colors.background } }} />
      </QueryClientProvider>
    </SafeAreaProvider>
  );
}
