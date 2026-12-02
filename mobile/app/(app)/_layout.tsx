import { Redirect, Stack } from 'expo-router';

import { useSessionStore } from '@/features/auth/sessionStore';
import { usePushRegistration } from '@/features/notifications/pushRegistration';
import { useTheme } from '@/theme';

/** Screens for signed-in users. When the session ends (sign-out, expiry, deletion) the user goes back to the welcome screen. */
export default function SignedInLayout() {
  const status = useSessionStore((s) => s.status);
  usePushRegistration();
  const { colors } = useTheme();
  if (status === 'signedOut') {
    return <Redirect href="/welcome" />;
  }
  return (
    <Stack
      screenOptions={{
        headerShadowVisible: false,
        headerStyle: { backgroundColor: colors.background },
        headerTintColor: colors.primary,
        headerTitleStyle: { color: colors.text },
        contentStyle: { backgroundColor: colors.background },
      }}
    >
      <Stack.Screen name="map" options={{ headerShown: false }} />
      <Stack.Screen name="gyms/search" options={{ title: 'Find a gym' }} />
      <Stack.Screen name="gyms/suggest" options={{ title: 'Suggest a gym' }} />
      <Stack.Screen name="gyms/[id]/index" options={{ title: 'Gym' }} />
      <Stack.Screen name="gyms/[id]/report" options={{ title: 'Report a problem' }} />
      <Stack.Screen name="lifts/new" options={{ title: 'Log a lift' }} />
      <Stack.Screen name="users/[username]" options={{ title: 'Lifter' }} />
      <Stack.Screen name="feed" options={{ title: 'Feed' }} />
      <Stack.Screen name="posts/new" options={{ title: 'New post' }} />
      <Stack.Screen name="posts/[id]" options={{ title: 'Post' }} />
      <Stack.Screen name="people/search" options={{ title: 'Find lifters' }} />
      <Stack.Screen name="people/[kind]" options={{ title: 'Lifters' }} />
      <Stack.Screen name="profile" options={{ title: 'Profile' }} />
      <Stack.Screen name="edit-profile" options={{ title: 'Edit profile' }} />
      <Stack.Screen name="settings" options={{ title: 'Settings' }} />
      <Stack.Screen name="status" options={{ title: 'Server status' }} />
      <Stack.Screen name="notifications" options={{ title: 'Notifications' }} />
      <Stack.Screen name="notification-settings" options={{ title: 'Push notifications' }} />
      <Stack.Screen name="report" options={{ title: 'Report' }} />
    </Stack>
  );
}
