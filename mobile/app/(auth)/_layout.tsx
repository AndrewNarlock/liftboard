import { Redirect, Stack } from 'expo-router';

import { useSessionStore } from '@/features/auth/sessionStore';
import { useTheme } from '@/theme';

/** Screens for signed-out users. A signed-in user is sent to their profile. */
export default function AuthLayout() {
  const status = useSessionStore((s) => s.status);
  const { colors } = useTheme();
  if (status === 'signedIn') {
    return <Redirect href="/profile" />;
  }
  return (
    <Stack
      screenOptions={{
        headerTitle: '',
        headerShadowVisible: false,
        headerStyle: { backgroundColor: colors.background },
        headerTintColor: colors.primary,
        contentStyle: { backgroundColor: colors.background },
      }}
    >
      <Stack.Screen name="welcome" options={{ headerShown: false }} />
    </Stack>
  );
}
