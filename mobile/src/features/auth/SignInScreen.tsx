import { useMutation } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { Platform, View } from 'react-native';

import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { emailProblem, submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { login } from './authApi';
import { signedIn } from './sessionManager';

/** Log in with email and password. */
export function SignInScreen() {
  const { spacing } = useTheme();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [emailError, setEmailError] = useState<string | undefined>();

  const signIn = useMutation({
    mutationFn: async () => {
      const session = await login({ email: email.trim(), password, deviceName: Platform.OS });
      await signedIn(session);
    },
    onSuccess: () => router.replace('/profile'),
  });

  const submit = () => {
    const problem = emailProblem(email);
    setEmailError(problem);
    if (!problem && password) {
      signIn.mutate();
    }
  };

  return (
    <Screen title="Log in">
      <View style={{ gap: spacing.md }}>
        <TextField
          label="Email"
          value={email}
          onChangeText={setEmail}
          error={emailError}
          autoCapitalize="none"
          autoComplete="email"
          keyboardType="email-address"
          textContentType="emailAddress"
        />
        <TextField
          label="Password"
          value={password}
          onChangeText={setPassword}
          secureTextEntry
          autoCapitalize="none"
          autoComplete="current-password"
          textContentType="password"
          onSubmitEditing={submit}
        />
        <FormMessage message={signIn.isError ? submitMessage(signIn.error) : null} />
        <PrimaryButton label="Log in" onPress={submit} disabled={!password} loading={signIn.isPending} />
        <PrimaryButton label="Forgot password?" variant="secondary" onPress={() => router.push('/forgot-password')} />
      </View>
    </Screen>
  );
}
