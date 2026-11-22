import { useMutation, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, View } from 'react-native';

import type { MyProfile, UpdateProfileRequest } from '@/api/schema';
import { BirthDateField } from '@/components/BirthDateField';
import { ChoiceGroup } from '@/components/ChoiceGroup';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { birthDateProblem, compactErrors, type FieldErrors, serverFieldErrors, submitMessage } from '@/lib/forms';
import { formatWeight, kgToLb, parseWeight } from '@/lib/units';
import { type Division, DIVISIONS } from '@/lib/divisions';
import { useTheme } from '@/theme';

import { recordBodyWeight, updateMyProfile } from './profileApi';
import { myProfileQueryKey, useMyProfile } from './useMyProfile';

/** Edit name, bio, height, body weight, division and birth date. Weights are entered in the user's unit. */
export function EditProfileScreen() {
  const { colors } = useTheme();
  const { data: profile } = useMyProfile();
  if (!profile) {
    return (
      <Screen>
        <ActivityIndicator accessibilityLabel="Loading your profile" color={colors.primary} />
      </Screen>
    );
  }
  return <EditProfileForm profile={profile} />;
}

function EditProfileForm({ profile }: { readonly profile: MyProfile }) {
  const { spacing } = useTheme();
  const queryClient = useQueryClient();
  const unit = profile.unitPreference;
  const [displayName, setDisplayName] = useState(profile.displayName ?? '');
  const [bio, setBio] = useState(profile.bio ?? '');
  const [height, setHeight] = useState(profile.heightCm != null ? String(profile.heightCm) : '');
  const [weight, setWeight] = useState('');
  const [birthDate, setBirthDate] = useState(profile.birthDate);
  const [division, setDivision] = useState<Division>(profile.division);
  const [errors, setErrors] = useState<FieldErrors>({});

  const save = useMutation({
    mutationFn: async ({ changes, weightKg }: { changes: UpdateProfileRequest; weightKg: number | null }) => {
      if (weightKg != null) {
        await recordBodyWeight(weightKg);
      }
      return updateMyProfile(changes);
    },
    onSuccess: (updated) => {
      queryClient.setQueryData(myProfileQueryKey, updated);
      router.back();
    },
    onError: (error) => setErrors(serverFieldErrors(error)),
  });

  const submit = () => {
    const heightCm = height.trim() ? Number(height) : null;
    const weightKg = weight.trim() ? parseWeight(weight, unit) : null;
    const found = compactErrors({
      displayName: displayName.trim().length > 50 ? 'Use at most 50 characters.' : undefined,
      bio: bio.trim().length > 300 ? 'Use at most 300 characters.' : undefined,
      heightCm:
        heightCm != null && (!Number.isInteger(heightCm) || heightCm < 100 || heightCm > 250)
          ? 'Enter your height in centimetres, 100 to 250.'
          : undefined,
      weightKg:
        weight.trim() && (weightKg == null || weightKg < 25 || weightKg > 350)
          ? `Enter a weight between ${formatWeight(25, unit)} and ${formatWeight(350, unit)}.`
          : undefined,
      birthDate: birthDateProblem(birthDate),
    });
    setErrors(found);
    if (Object.keys(found).length > 0) {
      return;
    }
    save.mutate({
      changes: { displayName: displayName.trim(), bio: bio.trim(), birthDate, division, heightCm: heightCm ?? undefined },
      weightKg,
    });
  };

  const latest =
    profile.bodyWeightKg != null ? `Latest: ${formatWeight(profile.bodyWeightKg, unit)}` : 'Used to place you in a weight class.';
  return (
    <Screen title="Edit profile">
      <View style={{ gap: spacing.md }}>
        <TextField label="Display name" value={displayName} onChangeText={setDisplayName} error={errors.displayName} maxLength={50} />
        <TextField label="Bio" value={bio} onChangeText={setBio} error={errors.bio} multiline maxLength={300} />
        <TextField
          label="Height (cm)"
          value={height}
          onChangeText={setHeight}
          error={errors.heightCm}
          keyboardType="number-pad"
          hint="Private."
        />
        <TextField
          label={`Body weight (${unit === 'KG' ? 'kg' : 'lb'})`}
          value={weight}
          onChangeText={setWeight}
          error={errors.weightKg}
          keyboardType="decimal-pad"
          placeholder={profile.bodyWeightKg != null ? (unit === 'KG' ? String(profile.bodyWeightKg) : kgToLb(profile.bodyWeightKg).toFixed(1)) : undefined}
          hint={`${latest} Private: others only see your weight class.`}
        />
        <BirthDateField value={birthDate} onChange={setBirthDate} error={errors.birthDate} />
        <ChoiceGroup label="Leaderboard division" choices={DIVISIONS} value={division} onChange={setDivision} />
        <FormMessage message={save.isError ? submitMessage(save.error) : null} />
        <PrimaryButton label="Save" onPress={submit} loading={save.isPending} />
      </View>
    </Screen>
  );
}
