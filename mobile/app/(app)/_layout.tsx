import { Redirect, Stack } from 'expo-router';

import { useSessionStore } from '@/features/auth/sessionStore';
import { useTheme } from '@/theme';

/** Screens for signed-in users. When the session ends (sign-out, expiry, deletion) the user goes back to the welcome screen. */
export default function SignedInLayout() {
  const status = useSessionStore((s) => s.status);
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
      <Stack.Screen name="profile" options={{ title: 'Profile' }} />
      <Stack.Screen name="edit-profile" options={{ title: 'Edit profile' }} />
      <Stack.Screen name="settings" options={{ title: 'Settings' }} />
      <Stack.Screen name="status" options={{ title: 'Server status' }} />
    </Stack>
  );
}
