import { useMutation } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { Pressable, StyleSheet, Switch, Text, View } from 'react-native';

import type { SignupRequest } from '@/api/schema';
import { BirthDateField } from '@/components/BirthDateField';
import { ChoiceGroup } from '@/components/ChoiceGroup';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import {
  birthDateProblem,
  compactErrors,
  emailProblem,
  type FieldErrors,
  passwordProblem,
  serverFieldErrors,
  submitMessage,
  usernameProblem,
} from '@/lib/forms';
import { type Division, DIVISIONS } from '@/lib/divisions';
import { useTheme } from '@/theme';

import { startSignup } from './authApi';

/**
 * Email signup, step 1: the form. On success the server emails a code and the app moves to the
 * code screen. The answer is the same whether or not the email already has an account.
 */
export function SignUpScreen() {
  const { colors, spacing } = useTheme();
  const [email, setEmail] = useState('');
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [birthDate, setBirthDate] = useState('');
  const [division, setDivision] = useState<Division | null>(null);
  const [adult, setAdult] = useState(false);
  const [errors, setErrors] = useState<FieldErrors>({});

  const signup = useMutation({
    mutationFn: (body: SignupRequest) => startSignup(body),
    onSuccess: (_, body) => router.push({ pathname: '/verify-email', params: { email: body.email } }),
    onError: (error) => setErrors(serverFieldErrors(error)),
  });

  const submit = () => {
    const found = compactErrors({
      email: emailProblem(email),
      username: usernameProblem(username),
      password: passwordProblem(password),
      birthDate: birthDateProblem(birthDate),
      division: division ? undefined : 'Choose a division.',
      confirmAdult: adult ? undefined : 'Please confirm you are 18 or older.',
    });
    setErrors(found);
    if (Object.keys(found).length > 0 || !division) {
      return;
    }
    signup.mutate({ email: email.trim(), username, password, birthDate, division, confirmAdult: true });
  };

  return (
    <Screen title="Create your account" subtitle="We'll email you a code to confirm it's you.">
      <View style={{ gap: spacing.md }}>
        <TextField
          label="Email"
          value={email}
          onChangeText={setEmail}
          error={errors.email}
          autoCapitalize="none"
          autoComplete="email"
          keyboardType="email-address"
          textContentType="emailAddress"
        />
        <TextField
          label="Username"
          value={username}
          onChangeText={setUsername}
          error={errors.username}
          hint="Shown on leaderboards. Letters, numbers and underscores."
          autoCapitalize="none"
          autoCorrect={false}
          autoComplete="username-new"
          maxLength={20}
        />
        <TextField
          label="Password"
          value={password}
          onChangeText={setPassword}
          error={errors.password}
          hint="At least 10 characters. A short phrase works well."
          secureTextEntry
          autoCapitalize="none"
          autoComplete="new-password"
          textContentType="newPassword"
        />
        <BirthDateField value={birthDate} onChange={setBirthDate} error={errors.birthDate} />
        <ChoiceGroup
          label="Leaderboard division"
          choices={DIVISIONS}
          value={division}
          onChange={setDivision}
          error={errors.division}
        />
        <Pressable
          accessibilityRole="checkbox"
          accessibilityState={{ checked: adult }}
          accessibilityLabel="I am 18 or older"
          onPress={() => setAdult(!adult)}
          style={[styles.row, { gap: spacing.md }]}
        >
          <Switch value={adult} onValueChange={setAdult} accessibilityElementsHidden importantForAccessibility="no" />
          <Text style={{ color: colors.text, fontSize: 16, flex: 1 }}>I am 18 or older</Text>
        </Pressable>
        {errors.confirmAdult ? <Text style={{ color: colors.danger }}>{errors.confirmAdult}</Text> : null}
        <FormMessage message={signup.isError ? submitMessage(signup.error) : null} />
        <PrimaryButton label="Continue" onPress={submit} loading={signup.isPending} />
      </View>
    </Screen>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', minHeight: 48 },
});
