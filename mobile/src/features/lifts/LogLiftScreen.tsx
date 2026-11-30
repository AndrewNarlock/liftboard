import { router } from 'expo-router';
import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';

import { ChoiceGroup } from '@/components/ChoiceGroup';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { serverFieldErrors, submitMessage, type FieldErrors } from '@/lib/forms';
import { formatWeight, kgToLb, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { AudienceChoice, type PostAudience } from '../feed/AudienceChoice';
import { useCreatePost } from '../feed/useFeed';
import { GymChooser, useGymChoice } from '../gyms/GymChooser';
import { BOARD_LABELS, ordinal, type LiftType } from '../leaderboard/labels';
import { useMyProfile } from '../profile/useMyProfile';

import { checkLiftForm, isBodyWeightFresh, LIFT_CHOICES, type LiftFormValues } from './liftForm';
import { useLogLift, type LoggedLift } from './useLifts';

/** Props for {@link LogLiftScreen}. */
export interface LogLiftScreenProps {
  /** A gym to log at, from the route; without one the nearest gym is picked. */
  readonly gymId?: string;
}

const EMPTY: LiftFormValues = { liftType: null, weight: '', reps: '', bodyWeight: '', note: '' };

/** A body weight in the user's unit, as an editable number. */
function bodyWeightText(kg: number, unit: WeightUnit): string {
  const value = unit === 'KG' ? kg : kgToLb(kg);
  return String(Math.round(value * 10) / 10);
}

/**
 * Logs a lift: pick the gym (the nearest one is chosen for you), the lift, weight and reps, and
 * confirm your body weight. Afterwards it shows the estimated one-rep max and your new rank.
 * The phone's position is sent only to check that you are at the gym; it is never stored.
 */
export function LogLiftScreen({ gymId }: LogLiftScreenProps) {
  const { colors, spacing } = useTheme();
  const profile = useMyProfile();
  const unit: WeightUnit = profile.data?.unitPreference ?? 'KG';
  const gymChoice = useGymChoice(gymId);
  const { gym, position } = gymChoice;
  const [values, setValues] = useState<LiftFormValues>(EMPTY);
  const [errors, setErrors] = useState<FieldErrors>({});
  const [result, setResult] = useState<LoggedLift | null>(null);
  const logLift = useLogLift();

  const fresh = isBodyWeightFresh(profile.data?.bodyWeightRecordedAt);
  const latestKg = profile.data?.bodyWeightKg ?? null;
  // A recent body weight is filled in for the user; an old one has to be entered again. What the
  // user types replaces it.
  const [typedBodyWeight, setTypedBodyWeight] = useState<string | null>(null);
  const bodyWeight = typedBodyWeight ?? (latestKg !== null && fresh ? bodyWeightText(latestKg, unit) : '');

  const set = (field: keyof LiftFormValues) => (text: string) => setValues((v) => ({ ...v, [field]: text }));

  const submit = () => {
    if (!gym) {
      setErrors({ gymId: 'Choose the gym you lifted at.' });
      return;
    }
    const checked = checkLiftForm({ ...values, bodyWeight }, unit, latestKg, fresh);
    setErrors(checked.errors);
    if (!checked.request) {
      return;
    }
    logLift.mutate(
      { ...checked.request, gymId: gym.id, ...(position ? { latitude: position.latitude, longitude: position.longitude } : {}) },
      {
        onSuccess: (logged) => setResult(logged),
        onError: (error) => setErrors(serverFieldErrors(error)),
      },
    );
  };

  if (result) {
    return (
      <LiftResult
        result={result}
        unit={unit}
        privateProfile={profile.data?.profileVisibility === 'FOLLOWERS'}
        onAnother={() => {
          setResult(null);
          setValues((v) => ({ ...EMPTY, liftType: v.liftType }));
          logLift.reset();
        }}
      />
    );
  }

  return (
    <Screen title="Log a lift">
      <GymChooser choice={gymChoice} unit={unit} error={errors.gymId || undefined} onChosen={() => setErrors((e) => ({ ...e, gymId: '' }))} />

      <ChoiceGroup<LiftType>
        label="Lift"
        choices={LIFT_CHOICES}
        value={values.liftType}
        onChange={(liftType) => setValues((v) => ({ ...v, liftType }))}
        error={errors.liftType}
      />
      <View style={[styles.row, { gap: spacing.md }]}>
        <View style={styles.grow}>
          <TextField
            label={`Weight (${unit === 'KG' ? 'kg' : 'lb'})`}
            value={values.weight}
            onChangeText={set('weight')}
            keyboardType="decimal-pad"
            error={errors.weightKg}
          />
        </View>
        <View style={styles.grow}>
          <TextField label="Reps" value={values.reps} onChangeText={set('reps')} keyboardType="number-pad" hint="1 to 10" error={errors.reps} />
        </View>
      </View>
      <TextField
        label={`Your body weight (${unit === 'KG' ? 'kg' : 'lb'})`}
        value={bodyWeight}
        onChangeText={setTypedBodyWeight}
        keyboardType="decimal-pad"
        hint={
          fresh
            ? 'Private. Only your weight class is shown to others.'
            : latestKg !== null
              ? 'Your last body weight is more than 30 days old. Enter it again. Only your weight class is shown.'
              : 'Private. Only your weight class is shown to others.'
        }
        error={errors.bodyWeightKg}
      />
      <TextField label="Note (optional)" value={values.note} onChangeText={set('note')} maxLength={280} multiline error={errors.note} />
      <FormMessage
        message={logLift.isError && Object.keys(serverFieldErrors(logLift.error)).length === 0 ? submitMessage(logLift.error) : null}
      />
      <PrimaryButton label="Log lift" onPress={submit} loading={logLift.isPending} />
      <Text style={{ color: colors.textMuted, fontSize: 12 }}>
        New lifts go on the gym&apos;s Unverified board. LiftBoard is for tracking and motivation, not training advice.
      </Text>
    </Screen>
  );
}

/** What the user sees after logging: the estimate, the new rank, and where to go next. */
function LiftResult({
  result,
  unit,
  privateProfile,
  onAnother,
}: {
  readonly result: LoggedLift;
  readonly unit: WeightUnit;
  readonly privateProfile: boolean;
  readonly onAnother: () => void;
}) {
  const { colors, spacing } = useTheme();
  const { lift, rank } = result;
  const board = BOARD_LABELS[lift.liftType].toLowerCase();
  return (
    <Screen title="Lift logged">
      <View style={{ gap: spacing.sm }}>
        <Text style={{ color: colors.text, fontSize: 18 }}>
          {BOARD_LABELS[lift.liftType]}: {formatWeight(lift.weightKg, unit)} × {lift.reps}
        </Text>
        <Text style={{ color: colors.text, fontSize: 16 }}>Estimated one-rep max: {formatWeight(lift.e1rmKg, unit)}</Text>
        {rank !== null ? (
          <Text accessibilityRole="header" style={[styles.rank, { color: colors.primary }]}>
            {rank === 1 ? `You hold the ${board} record` : `You're ${ordinal(rank)}`} at {lift.gymName ?? 'this gym'}
          </Text>
        ) : (
          <Text style={{ color: colors.textMuted }}>
            You are hidden from leaderboards. Turn on &quot;Appear on gym leaderboards&quot; in Settings to compete.
          </Text>
        )}
      </View>
      <PostIt liftId={lift.id} privateProfile={privateProfile} />
      <PrimaryButton label="See the board" variant="secondary" onPress={() => router.replace({ pathname: '/gyms/[id]', params: { id: lift.gymId } })} />
      <PrimaryButton label="Log another" variant="secondary" onPress={onAnother} />
    </Screen>
  );
}

/**
 * "Post it": shares the lift on the feed as a record post, with the rank it reached, an optional
 * caption, and who sees it (everyone, on Nearby around the lift's gym, or followers only). Nothing
 * is posted unless the lifter taps the button.
 */
function PostIt({ liftId, privateProfile }: { readonly liftId: string; readonly privateProfile: boolean }) {
  const { colors, spacing } = useTheme();
  const [caption, setCaption] = useState('');
  const [picked, setPicked] = useState<PostAudience>('PUBLIC');
  const audience: PostAudience = privateProfile ? 'FOLLOWERS' : picked;
  const create = useCreatePost();
  if (create.isSuccess) {
    return (
      <View style={{ gap: spacing.sm }}>
        <Text style={{ color: colors.success, fontWeight: '600' }}>
          {create.data.audience === 'PUBLIC' ? 'Posted. It shows on Nearby and in your followers’ feeds.' : 'Posted to your followers’ feeds.'}
        </Text>
        <PrimaryButton label="See the post" variant="secondary" onPress={() => router.push({ pathname: '/posts/[id]', params: { id: create.data.id } })} />
      </View>
    );
  }
  const trimmed = caption.trim();
  return (
    <View style={{ gap: spacing.sm }}>
      <TextField label="Caption (optional)" value={caption} onChangeText={setCaption} maxLength={1000} multiline />
      <AudienceChoice value={audience} onChange={setPicked} privateProfile={privateProfile} />
      <FormMessage message={create.isError ? submitMessage(create.error) : null} />
      <PrimaryButton
        label="Post it"
        loading={create.isPending}
        onPress={() => create.mutate({ liftId, body: trimmed.length > 0 ? trimmed : undefined, audience })}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  label: { fontSize: 15, fontWeight: '600' },
  row: { flexDirection: 'row', alignItems: 'flex-start' },
  spread: { justifyContent: 'space-between', alignItems: 'center' },
  shrink: { flexShrink: 1 },
  grow: { flex: 1 },
  option: { borderWidth: 1 },
  rank: { fontSize: 22, fontWeight: '700' },
});
