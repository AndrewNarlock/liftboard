import { Redirect, Stack } from 'expo-router';

import { useSessionStore } from '@/features/auth/sessionStore';
import { useTheme } from '@/theme';

/** Screens for signed-out users. A signed-in user is sent to their profile. */
export default function AuthLayout() {
  const status = useSessionStore((s) => s.status);
  const { colors } = useTheme();
  if (status === 'signedIn') {
    return <Redirect href="/map" />;
  }
  return (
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
      <Stack.Screen name="welcome" options={{ headerShown: false }} />
    </Stack>
  );
}
