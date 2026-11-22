import { useMutation } from '@tanstack/react-query';
import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { Platform, View } from 'react-native';

import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { emailProblem, passwordProblem, serverFieldErrors, submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { confirmPasswordReset, login, requestPasswordReset } from './authApi';
import { signedIn } from './sessionManager';

/** Forgotten password, step 1: ask for a reset code by email. */
export function ForgotPasswordScreen() {
  const { spacing } = useTheme();
  const [email, setEmail] = useState('');
  const [emailError, setEmailError] = useState<string | undefined>();

  const request = useMutation({
    mutationFn: () => requestPasswordReset(email.trim()),
    onSuccess: () => router.push({ pathname: '/reset-password', params: { email: email.trim() } }),
  });

  const submit = () => {
    const problem = emailProblem(email);
    setEmailError(problem);
    if (!problem) {
      request.mutate();
    }
  };

  return (
    <Screen title="Reset your password" subtitle="We'll email you a code if this address has an account.">
      <View style={{ gap: spacing.md }}>
        <TextField
          label="Email"
          value={email}
          onChangeText={setEmail}
          error={emailError}
          autoCapitalize="none"
          autoComplete="email"
          keyboardType="email-address"
        />
        <FormMessage message={request.isError ? submitMessage(request.error) : null} />
        <PrimaryButton label="Send code" onPress={submit} loading={request.isPending} />
      </View>
    </Screen>
  );
}

/**
 * Forgotten password, step 2: the emailed code and a new password. Every device is signed out by
 * the server; this one then signs in with the new password.
 */
export function ResetPasswordScreen() {
  const { spacing } = useTheme();
  const { email = '' } = useLocalSearchParams<{ email?: string }>();
  const [code, setCode] = useState('');
  const [password, setPassword] = useState('');
  const [passwordError, setPasswordError] = useState<string | undefined>();

  const reset = useMutation({
    mutationFn: async () => {
      await confirmPasswordReset({ email, code, newPassword: password });
      const session = await login({ email, password, deviceName: Platform.OS });
      await signedIn(session);
    },
    onSuccess: () => router.replace('/profile'),
    onError: (error) => setPasswordError(serverFieldErrors(error).newPassword),
  });

  const submit = () => {
    const problem = passwordProblem(password);
    setPasswordError(problem);
    if (!problem && code.length === 6) {
      reset.mutate();
    }
  };

  return (
    <Screen title="Choose a new password" subtitle={`Enter the code we sent to ${email}.`}>
      <View style={{ gap: spacing.md }}>
        <TextField
          label="Code"
          value={code}
          onChangeText={(text) => setCode(text.replace(/\D/g, '').slice(0, 6))}
          keyboardType="number-pad"
          textContentType="oneTimeCode"
          maxLength={6}
        />
        <TextField
          label="New password"
          value={password}
          onChangeText={setPassword}
          error={passwordError}
          hint="At least 10 characters."
          secureTextEntry
          autoCapitalize="none"
          autoComplete="new-password"
          textContentType="newPassword"
        />
        <FormMessage message={reset.isError && !passwordError ? submitMessage(reset.error) : null} />
        <PrimaryButton label="Set new password" onPress={submit} disabled={code.length !== 6} loading={reset.isPending} />
      </View>
    </Screen>
  );
}
