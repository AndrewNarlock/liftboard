import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import type { ApiFailure } from '@/api/errors';
import type { Gym, GymList, GymSummary } from '@/api/schema';
import { ChoiceGroup } from '@/components/ChoiceGroup';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { serverFieldErrors, submitMessage, type FieldErrors } from '@/lib/forms';
import { formatDistance, formatWeight, kgToLb, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { getGym, getNearbyGyms, type LatLng } from '../gyms/gymsApi';
import { locateUser } from '../gyms/location';
import { useDebouncedValue } from '../gyms/useDebouncedValue';
import { useGymSearch } from '../gyms/useGyms';
import { BOARD_LABELS, ordinal, type LiftType } from '../leaderboard/labels';
import { useMyProfile } from '../profile/useMyProfile';

import { checkLiftForm, isBodyWeightFresh, LIFT_CHOICES, type LiftFormValues } from './liftForm';
import { useLogLift, type LoggedLift } from './useLifts';

/** Props for {@link LogLiftScreen}. */
export interface LogLiftScreenProps {
  /** A gym to log at, from the route; without one the nearest gym is picked. */
  readonly gymId?: string;
}

/** How far to look for the nearest gym. */
const NEARBY_RADIUS_KM = 5;

interface ChosenGym {
  readonly id: string;
  readonly name: string;
  readonly address?: string | null;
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
  const [position, setPosition] = useState<LatLng | null>(null);
  const [chosen, setChosen] = useState<ChosenGym | null>(null);
  const [picking, setPicking] = useState(false);
  const [values, setValues] = useState<LiftFormValues>(EMPTY);
  const [errors, setErrors] = useState<FieldErrors>({});
  const [result, setResult] = useState<LoggedLift | null>(null);
  const logLift = useLogLift();

  const routeGym = useQuery<Gym, ApiFailure>({
    queryKey: ['gyms', 'one', gymId],
    queryFn: () => getGym(gymId as string),
    enabled: Boolean(gymId),
  });
  const nearby = useQuery<GymList, ApiFailure>({
    queryKey: ['gyms', 'nearby', position?.latitude, position?.longitude],
    queryFn: () => getNearbyGyms(position as LatLng, NEARBY_RADIUS_KM),
    enabled: position !== null,
  });

  useEffect(() => {
    let cancelled = false;
    // Never asks again here: the map already asked. Without permission the user picks the gym.
    void locateUser(false).then((located) => {
      if (!cancelled && located.status === 'granted' && located.position) {
        setPosition(located.position);
      }
    });
    return () => {
      cancelled = true;
    };
  }, []);

  const fresh = isBodyWeightFresh(profile.data?.bodyWeightRecordedAt);
  const latestKg = profile.data?.bodyWeightKg ?? null;
  // A recent body weight is filled in for the user; an old one has to be entered again. What the
  // user types replaces it.
  const [typedBodyWeight, setTypedBodyWeight] = useState<string | null>(null);
  const bodyWeight = typedBodyWeight ?? (latestKg !== null && fresh ? bodyWeightText(latestKg, unit) : '');

  const nearest = nearby.data?.gyms[0];
  const gym: ChosenGym | null =
    chosen ??
    (routeGym.data ? { id: routeGym.data.id, name: routeGym.data.name, address: routeGym.data.address } : null) ??
    (!gymId && nearest ? { id: nearest.id, name: nearest.name, address: nearest.address } : null);
  const isNearestPick = !chosen && !gymId && gym !== null;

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
      <View style={{ gap: spacing.xs }}>
        <Text style={[styles.label, { color: colors.text }]}>Gym</Text>
        {gym && !picking ? (
          <View accessibilityLabel={`Gym ${gym.name}`} style={[styles.row, styles.spread, { gap: spacing.sm }]}>
            <View style={styles.shrink}>
              <Text style={{ color: colors.text, fontSize: 16, fontWeight: '600' }}>{gym.name}</Text>
              {isNearestPick ? <Text style={{ color: colors.textMuted, fontSize: 13 }}>Nearest gym to you</Text> : null}
            </View>
            <Pressable accessibilityRole="button" accessibilityLabel="Change gym" onPress={() => setPicking(true)} hitSlop={8}>
              <Text style={{ color: colors.primary, fontWeight: '600' }}>Change</Text>
            </Pressable>
          </View>
        ) : null}
        {routeGym.isPending && gymId ? <ActivityIndicator accessibilityLabel="Loading gym" color={colors.primary} /> : null}
        {!gym || picking ? (
          <GymPicker
            near={position}
            nearby={nearby.data?.gyms ?? []}
            unit={unit}
            onPick={(picked) => {
              setChosen(picked);
              setPicking(false);
              setErrors((e) => ({ ...e, gymId: '' }));
            }}
          />
        ) : null}
        {errors.gymId ? <Text style={{ color: colors.danger, fontSize: 13 }}>{errors.gymId}</Text> : null}
      </View>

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

/** Search and nearby gyms, to choose where the lift happened. */
function GymPicker({
  near,
  nearby,
  unit,
  onPick,
}: {
  readonly near: LatLng | null;
  readonly nearby: readonly GymSummary[];
  readonly unit: WeightUnit;
  readonly onPick: (gym: ChosenGym) => void;
}) {
  const { colors, spacing, radius } = useTheme();
  const [text, setText] = useState('');
  const debounced = useDebouncedValue(text, 300);
  const search = useGymSearch(debounced, near);
  const gyms = text.trim().length >= 2 ? (search.data?.gyms ?? []) : nearby;
  return (
    <View style={{ gap: spacing.sm }}>
      <TextField label="Find your gym" value={text} onChangeText={setText} autoCorrect={false} placeholder="Name or address" />
      {search.isFetching ? <ActivityIndicator accessibilityLabel="Searching gyms" color={colors.primary} /> : null}
      {gyms.map((g) => (
        <Pressable
          key={g.id}
          accessibilityRole="button"
          accessibilityLabel={`Choose ${g.name}`}
          onPress={() => onPick({ id: g.id, name: g.name, address: g.address })}
          style={[styles.option, { borderColor: colors.border, borderRadius: radius.sm, padding: spacing.sm, backgroundColor: colors.surface }]}
        >
          <Text style={{ color: colors.text, fontWeight: '600' }}>{g.name}</Text>
          <Text style={{ color: colors.textMuted, fontSize: 13 }}>
            {[g.address, g.distanceMeters != null ? formatDistance(g.distanceMeters, unit) : null].filter(Boolean).join(' · ')}
          </Text>
        </Pressable>
      ))}
      {text.trim().length < 2 && nearby.length === 0 ? (
        <Text style={{ color: colors.textMuted, fontSize: 13 }}>Type at least 2 letters to search.</Text>
      ) : null}
    </View>
  );
}

/** What the user sees after logging: the estimate, the new rank, and where to go next. */
function LiftResult({ result, unit, onAnother }: { readonly result: LoggedLift; readonly unit: WeightUnit; readonly onAnother: () => void }) {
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
      <PrimaryButton label="See the board" onPress={() => router.replace({ pathname: '/gyms/[id]', params: { id: lift.gymId } })} />
      <PrimaryButton label="Log another" variant="secondary" onPress={onAnother} />
    </Screen>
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
