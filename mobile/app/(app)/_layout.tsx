import { Redirect, Stack } from 'expo-router';

import { useSessionStore } from '@/features/auth/sessionStore';
import { usePushRegistration } from '@/features/notifications/pushRegistration';
import { CelebrationOverlay } from '@/features/progress/CelebrationOverlay';
import { useTimeZoneSync } from '@/features/progress/useProgress';
import { useTheme } from '@/theme';

/**
 * Screens for signed-in users: the tabs, with every other screen pushed on top of them. Pushed
 * screens draw their own large title, so the bar above them only holds the back arrow. When the
 * session ends (sign-out, expiry, deletion) the user goes back to the welcome screen. New badges
 * and level-ups are celebrated over whatever screen is open, and the phone's time zone is sent once.
 */
export default function SignedInLayout() {
  const status = useSessionStore((s) => s.status);
  usePushRegistration();
  useTimeZoneSync();
  const { colors } = useTheme();
  if (status === 'signedOut') {
    return <Redirect href="/welcome" />;
  }
  return (
    <>
      <Stack
        screenOptions={{
          headerTitle: '',
          headerBackButtonDisplayMode: 'minimal',
          headerShadowVisible: false,
          headerTransparent: false,
          headerStyle: { backgroundColor: colors.background },
          headerTintColor: colors.text,
          contentStyle: { backgroundColor: colors.background },
        }}
      >
        <Stack.Screen name="(tabs)" options={{ headerShown: false }} />
        <Stack.Screen name="lifts/new" options={{ title: 'Log a lift', presentation: 'modal', headerShown: false }} />
        <Stack.Screen name="gyms/search" options={{ title: 'Find a gym' }} />
        <Stack.Screen name="gyms/suggest" options={{ title: 'Suggest a gym' }} />
        <Stack.Screen name="gyms/[id]/index" options={{ title: 'Gym' }} />
        <Stack.Screen name="gyms/[id]/report" options={{ title: 'Report a problem' }} />
        <Stack.Screen name="users/[username]" options={{ title: 'Lifter' }} />
        <Stack.Screen name="posts/new" options={{ title: 'New post' }} />
        <Stack.Screen name="posts/[id]" options={{ title: 'Post' }} />
        <Stack.Screen name="people/search" options={{ title: 'Find lifters' }} />
        <Stack.Screen name="people/[kind]" options={{ title: 'Lifters' }} />
        <Stack.Screen name="edit-profile" options={{ title: 'Edit profile' }} />
        <Stack.Screen name="settings" options={{ title: 'Settings' }} />
        <Stack.Screen name="status" options={{ title: 'Server status' }} />
        <Stack.Screen name="notification-settings" options={{ title: 'Push notifications' }} />
        <Stack.Screen name="report" options={{ title: 'Report' }} />
        <Stack.Screen name="achievements/index" options={{ title: 'Achievements' }} />
        <Stack.Screen name="achievements/[username]" options={{ title: 'Achievements' }} />
        <Stack.Screen name="training/routine" options={{ title: 'Routine' }} />
        <Stack.Screen name="training/workout" options={{ title: 'Workout' }} />
        <Stack.Screen name="training/day" options={{ title: 'Workouts' }} />
      </Stack>
      <CelebrationOverlay />
    </>
  );
}
