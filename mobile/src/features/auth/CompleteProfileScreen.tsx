import { useMutation } from '@tanstack/react-query';
import { Redirect, router } from 'expo-router';
import { useState } from 'react';
import { Platform, Pressable, Switch, Text, View } from 'react-native';

import { BirthDateField } from '@/components/BirthDateField';
import { ChoiceGroup } from '@/components/ChoiceGroup';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import {
  birthDateProblem,
  compactErrors,
  type FieldErrors,
  serverFieldErrors,
  submitMessage,
  usernameProblem,
} from '@/lib/forms';
import { type Division, DIVISIONS } from '@/lib/divisions';
import { useTheme } from '@/theme';

import { socialSignIn } from './authApi';
import { usePendingSocialSignIn } from './pendingSocialSignIn';
import { signedIn } from './sessionManager';

/**
 * First Apple (or Google) sign-in: the details LiftBoard needs before creating the account.
 * The provider's token is held in memory only and expires within minutes, so a slow form may
 * need a fresh sign-in.
 */
export function CompleteProfileScreen() {
  const { colors, spacing } = useTheme();
  const pending = usePendingSocialSignIn((s) => s.pending);
  const clearPending = usePendingSocialSignIn((s) => s.set);
  const [username, setUsername] = useState('');
  const [birthDate, setBirthDate] = useState('');
  const [division, setDivision] = useState<Division | null>(null);
  const [adult, setAdult] = useState(false);
  const [errors, setErrors] = useState<FieldErrors>({});

  const complete = useMutation({
    mutationFn: async (chosen: Division) => {
      if (!pending) {
        throw new Error('No sign-in in progress');
      }
      const result = await socialSignIn({
        provider: pending.provider,
        idToken: pending.idToken,
        nonce: pending.nonce,
        deviceName: Platform.OS,
        profile: { username, birthDate, division: chosen, confirmAdult: true },
      });
      if (!result.session) {
        throw new Error('The account was not created');
      }
      await signedIn(result.session);
    },
    onSuccess: () => {
      clearPending(null);
      router.replace('/profile');
    },
    onError: (error) => setErrors(serverFieldErrors(error)),
  });

  if (!pending) {
    return <Redirect href="/welcome" />;
  }

  const submit = () => {
    const found = compactErrors({
      username: usernameProblem(username),
      birthDate: birthDateProblem(birthDate),
      division: division ? undefined : 'Choose a division.',
      confirmAdult: adult ? undefined : 'Please confirm you are 18 or older.',
    });
    setErrors(found);
    if (Object.keys(found).length === 0 && division) {
      complete.mutate(division);
    }
  };

  return (
    <Screen
      title="Almost there"
      subtitle={pending.email ? `Creating an account for ${pending.email}.` : 'A few details to set up your account.'}
    >
      <View style={{ gap: spacing.md }}>
        <TextField
          label="Username"
          value={username}
          onChangeText={setUsername}
          error={errors.username}
          hint="Shown on leaderboards."
          autoCapitalize="none"
          autoCorrect={false}
          maxLength={20}
        />
        <BirthDateField value={birthDate} onChange={setBirthDate} error={errors.birthDate} />
        <ChoiceGroup label="Leaderboard division" choices={DIVISIONS} value={division} onChange={setDivision} error={errors.division} />
        <Pressable
          accessibilityRole="checkbox"
          accessibilityState={{ checked: adult }}
          accessibilityLabel="I am 18 or older"
          onPress={() => setAdult(!adult)}
          style={{ flexDirection: 'row', alignItems: 'center', gap: spacing.md, minHeight: 48 }}
        >
          <Switch value={adult} onValueChange={setAdult} accessibilityElementsHidden importantForAccessibility="no" />
          <Text style={{ color: colors.text, fontSize: 16 }}>I am 18 or older</Text>
        </Pressable>
        {errors.confirmAdult ? <Text style={{ color: colors.danger }}>{errors.confirmAdult}</Text> : null}
        <FormMessage message={complete.isError ? submitMessage(complete.error) : null} />
        <PrimaryButton label="Create account" onPress={submit} loading={complete.isPending} />
      </View>
    </Screen>
  );
}
