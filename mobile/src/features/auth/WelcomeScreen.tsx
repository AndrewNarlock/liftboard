import { useMutation } from '@tanstack/react-query';
import * as AppleAuthentication from 'expo-apple-authentication';
import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { Platform, StyleSheet, Text, View } from 'react-native';

import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { isAppleSignInAvailable, signInWithApple } from './appleSignIn';
import { socialSignIn } from './authApi';
import { usePendingSocialSignIn } from './pendingSocialSignIn';
import { signedIn } from './sessionManager';

/**
 * The first screen for a signed-out user: create an account, log in, or continue with Apple.
 * Google sign-in is added once its client ids exist (it needs a development build).
 */
export function WelcomeScreen() {
  const { colors, spacing } = useTheme();
  const [appleAvailable, setAppleAvailable] = useState(false);
  const setPending = usePendingSocialSignIn((s) => s.set);

  useEffect(() => {
    let active = true;
    void isAppleSignInAvailable().then((available) => {
      if (active) {
        setAppleAvailable(available);
      }
    });
    return () => {
      active = false;
    };
  }, []);

  const apple = useMutation({
    mutationFn: async () => {
      const credential = await signInWithApple();
      if (!credential) {
        return 'cancelled' as const;
      }
      const result = await socialSignIn({
        provider: 'APPLE',
        idToken: credential.idToken,
        nonce: credential.nonce,
        deviceName: Platform.OS,
      });
      if (result.outcome === 'SIGNED_IN' && result.session) {
        await signedIn(result.session);
        return 'signedIn' as const;
      }
      setPending({ provider: 'APPLE', idToken: credential.idToken, nonce: credential.nonce, email: result.email });
      router.push('/complete-profile');
      return 'profileRequired' as const;
    },
  });

  return (
    <Screen>
      <View style={[styles.hero, { gap: spacing.sm }]}>
        <Text accessibilityRole="header" style={[styles.title, { color: colors.text }]}>
          LiftBoard
        </Text>
        <Text style={[styles.tagline, { color: colors.textMuted }]}>
          Log your lifts at real gyms and see where you rank.
        </Text>
      </View>
      <View style={{ gap: spacing.md }}>
        {appleAvailable ? (
          <AppleAuthentication.AppleAuthenticationButton
            buttonType={AppleAuthentication.AppleAuthenticationButtonType.CONTINUE}
            buttonStyle={AppleAuthentication.AppleAuthenticationButtonStyle.BLACK}
            cornerRadius={12}
            style={styles.appleButton}
            onPress={() => apple.mutate()}
          />
        ) : null}
        <PrimaryButton label="Create an account" onPress={() => router.push('/sign-up')} />
        <PrimaryButton label="Log in" variant="secondary" onPress={() => router.push('/sign-in')} />
        <FormMessage message={apple.isError ? submitMessage(apple.error) : null} />
      </View>
      <Text style={[styles.legal, { color: colors.textMuted }]}>
        For people 18 and over. LiftBoard is for tracking and motivation, not medical or training advice.
      </Text>
    </Screen>
  );
}

const styles = StyleSheet.create({
  hero: { marginTop: 48, marginBottom: 24 },
  title: { fontSize: 40, fontWeight: '800' },
  tagline: { fontSize: 18 },
  appleButton: { width: '100%', height: 48 },
  legal: { fontSize: 13, textAlign: 'center' },
});
