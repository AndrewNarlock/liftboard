import { useMutation } from '@tanstack/react-query';
import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { Platform, View } from 'react-native';

import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { resendSignupCode, verifySignup } from './authApi';
import { signedIn } from './sessionManager';

/** Email signup, step 2: enter the emailed code. A correct code creates the account and signs in. */
export function VerifyEmailScreen() {
  const { spacing } = useTheme();
  const { email = '' } = useLocalSearchParams<{ email?: string }>();
  const [code, setCode] = useState('');
  const [notice, setNotice] = useState<string | null>(null);

  const verify = useMutation({
    mutationFn: async () => {
      const session = await verifySignup({ email, code: code.trim(), deviceName: Platform.OS });
      await signedIn(session);
    },
    onSuccess: () => router.replace('/profile'),
  });

  const resend = useMutation({
    mutationFn: () => resendSignupCode(email),
    onSuccess: () => setNotice('We sent a new code. It replaces the old one.'),
  });

  const error = verify.error ?? resend.error;
  return (
    <Screen title="Check your email" subtitle={`Enter the 6-digit code we sent to ${email}.`}>
      <View style={{ gap: spacing.md }}>
        <TextField
          label="Code"
          value={code}
          onChangeText={(text) => setCode(text.replace(/\D/g, '').slice(0, 6))}
          keyboardType="number-pad"
          textContentType="oneTimeCode"
          autoComplete="one-time-code"
          maxLength={6}
        />
        <FormMessage message={error ? submitMessage(error) : null} />
        <FormMessage tone="info" message={notice} />
        <PrimaryButton
          label="Create account"
          onPress={() => verify.mutate()}
          disabled={code.length !== 6}
          loading={verify.isPending}
        />
        <PrimaryButton
          label="Send a new code"
          variant="secondary"
          onPress={() => resend.mutate()}
          loading={resend.isPending}
        />
      </View>
    </Screen>
  );
}
