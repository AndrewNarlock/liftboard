import { Redirect } from 'expo-router';
import { ActivityIndicator, View } from 'react-native';

import { useSessionStore } from '@/features/auth/sessionStore';
import { useTheme } from '@/theme';

/** The entry point: waits for the saved session to load, then opens the right first screen. */
export default function Index() {
  const status = useSessionStore((s) => s.status);
  const { colors } = useTheme();
  if (status === 'loading') {
    return (
      <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center', backgroundColor: colors.background }}>
        <ActivityIndicator accessibilityLabel="Loading" color={colors.primary} />
      </View>
    );
  }
  return <Redirect href={status === 'signedIn' ? '/profile' : '/welcome'} />;
}
