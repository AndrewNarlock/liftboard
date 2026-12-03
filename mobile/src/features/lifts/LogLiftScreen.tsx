import { router } from 'expo-router';
import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';

import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { NumberStepper } from '@/components/NumberStepper';
import { Screen } from '@/components/Screen';
import { SheetBar } from '@/components/SheetBar';
import { TextField } from '@/components/TextField';
import { WeightText } from '@/components/WeightText';
import { serverFieldErrors, submitMessage, type FieldErrors } from '@/lib/forms';
import { formatWeight, kgToLb, parseWeight, unitLabel, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { AudienceChoice, type PostAudience } from '../feed/AudienceChoice';
import { useCreatePost } from '../feed/useFeed';
import { GymChooser, useGymChoice } from '../gyms/GymChooser';
import { BOARD_LABELS, LIFT_TYPES, ordinal, type LiftType } from '../leaderboard/labels';
import { LiftDisc, LiftPicker } from '../leaderboard/LiftPicker';
import { useBoardTop } from '../leaderboard/useLeaderboard';
import { useMyProfile } from '../profile/useMyProfile';

import {
  checkLiftForm,
  estimateOneRepMaxKg,
  isBodyWeightFresh,
  LIFT_CEILINGS_KG,
  LIFT_CHOICES,
  previewRank,
  type LiftFormValues,
  type RankPreview,
} from './liftForm';
import { PlateLoader } from './PlateLoader';
import { useLogLift, type LoggedLift } from './useLifts';

/** Props for {@link LogLiftScreen}. */
export interface LogLiftScreenProps {
  /** A gym to log at, from the route; without one the nearest gym is picked. */
  readonly gymId?: string;
  /** A lift to start with, from the route, such as `SQUAT`. Anything else is ignored. */
  readonly liftType?: string;
}

const EMPTY: LiftFormValues = { liftType: null, weight: '', reps: '', bodyWeight: '', note: '' };

/** How much the weight buttons add or take off: the smallest common plate pair. */
const WEIGHT_STEP: Readonly<Record<WeightUnit, number>> = { KG: 2.5, LB: 5 };
/** Where the weight starts when plus is pressed on an empty field: the empty bar. */
const EMPTY_BAR: Readonly<Record<WeightUnit, number>> = { KG: 20, LB: 45 };

/** A body weight in the user's unit, as an editable number. */
function bodyWeightText(kg: number, unit: WeightUnit): string {
  const value = unit === 'KG' ? kg : kgToLb(kg);
  return String(Math.round(value * 10) / 10);
}

/** The lift from the route, if it is one of the four ranked lifts. */
function liftFromRoute(value: string | undefined): LiftType | null {
  return LIFT_TYPES.find((lift) => lift === value) ?? null;
}

/** Closes the sheet: back to where it was opened, or to the map when it was opened from a link. */
function close(): void {
  if (router.canGoBack()) {
    router.back();
  } else {
    router.replace('/map');
  }
}

/**
 * Logs a lift in a sheet over the app: pick the gym (the nearest one is chosen for you), the lift,
 * the weight and reps with steppers, and confirm your body weight. While you fill it in, it shows
 * the plates on each side, the set with its estimated one-rep max, and where it would put you on the gym's
 * board. The phone's position is sent only to check that you are at the gym; it is never stored.
 */
export function LogLiftScreen({ gymId, liftType }: LogLiftScreenProps) {
  const { colors } = useTheme();
  const profile = useMyProfile();
  const unit: WeightUnit = profile.data?.unitPreference ?? 'KG';
  const gymChoice = useGymChoice(gymId);
  const { gym, position } = gymChoice;
  const [values, setValues] = useState<LiftFormValues>({ ...EMPTY, liftType: liftFromRoute(liftType) });
  const [errors, setErrors] = useState<FieldErrors>({});
  const [result, setResult] = useState<LoggedLift | null>(null);
  const logLift = useLogLift();
  const top = useBoardTop(gym?.id ?? null, values.liftType);

  const fresh = isBodyWeightFresh(profile.data?.bodyWeightRecordedAt);
  const latestKg = profile.data?.bodyWeightKg ?? null;
  // A recent body weight is filled in for the user; an old one has to be entered again. What the
  // user types replaces it.
  const [typedBodyWeight, setTypedBodyWeight] = useState<string | null>(null);
  const bodyWeight = typedBodyWeight ?? (latestKg !== null && fresh ? bodyWeightText(latestKg, unit) : '');

  const set = (field: keyof LiftFormValues) => (text: string) => setValues((v) => ({ ...v, [field]: text }));
  const unitName = unitLabel(unit);
  const weightKg = parseWeight(values.weight, unit);
  const reps = Number(values.reps);
  const estimateKg =
    weightKg !== null && Number.isInteger(reps) && reps >= 1 && reps <= 10 ? estimateOneRepMaxKg(weightKg, reps) : null;
  const typedWeight = Number(values.weight.trim().replace(',', '.'));
  const ceilingKg = LIFT_CEILINGS_KG[values.liftType ?? 'SQUAT'];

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
    <Screen topBar={<SheetBar title="Log a lift" left={{ label: 'Cancel', onPress: close }} />}>
      <GymChooser choice={gymChoice} unit={unit} error={errors.gymId || undefined} onChosen={() => setErrors((e) => ({ ...e, gymId: '' }))} />
      <View style={styles.group}>
        <Text style={[styles.label, { color: colors.textMuted }]}>Lift</Text>
        <LiftPicker<LiftType>
          label="Lift"
          choices={LIFT_CHOICES}
          value={values.liftType}
          onChange={(lift) => setValues((v) => ({ ...v, liftType: lift }))}
          error={errors.liftType}
        />
      </View>
      <NumberStepper
        label="Weight"
        inputLabel={`Weight (${unitName})`}
        value={values.weight}
        onChangeText={set('weight')}
        step={WEIGHT_STEP[unit]}
        min={0}
        max={unit === 'KG' ? ceilingKg : Math.floor(kgToLb(ceilingKg))}
        start={EMPTY_BAR[unit]}
        unit={unitName}
        decimal
        decreaseLabel={`Take off ${WEIGHT_STEP[unit]} ${unitName}`}
        increaseLabel={`Add ${WEIGHT_STEP[unit]} ${unitName}`}
        error={errors.weightKg}
      />
      <PlateLoader weight={Number.isFinite(typedWeight) && values.weight.trim() !== '' ? typedWeight : null} unit={unit} />
      <NumberStepper
        label="Reps"
        value={values.reps}
        onChangeText={set('reps')}
        step={1}
        min={1}
        max={10}
        decreaseLabel="One rep fewer"
        increaseLabel="One rep more"
        hint="1 to 10"
        error={errors.reps}
      />
      {estimateKg !== null && weightKg !== null && values.liftType ? (
        <SetPreviewCard
          liftType={values.liftType}
          weightKg={weightKg}
          reps={reps}
          e1rmKg={estimateKg}
          unit={unit}
          gymName={gym?.name}
          preview={profile.data?.showOnLeaderboards === false || !top.data ? null : previewRank(top.data, weightKg, reps)}
        />
      ) : null}
      <TextField
        label={`Your body weight (${unitName})`}
        value={bodyWeight}
        onChangeText={setTypedBodyWeight}
        keyboardType="decimal-pad"
        hint={
          fresh || latestKg === null
            ? 'Private. Only your weight class is shown to others.'
            : 'Your last body weight is more than 30 days old. Enter it again. Only your weight class is shown.'
        }
        error={errors.bodyWeightKg}
      />
      <TextField label="Note (optional)" value={values.note} onChangeText={set('note')} maxLength={280} multiline error={errors.note} />
      <FormMessage
        message={logLift.isError && Object.keys(serverFieldErrors(logLift.error)).length === 0 ? submitMessage(logLift.error) : null}
      />
      <PrimaryButton label="Log lift" onPress={submit} loading={logLift.isPending} />
      <Text style={[styles.footnote, { color: colors.textMuted }]}>
        New lifts go on the gym&apos;s Unverified board. LiftBoard is for tracking and motivation, not training advice.
      </Text>
    </Screen>
  );
}

/** Props for {@link SetPreviewCard}. */
interface SetPreviewCardProps {
  readonly liftType: LiftType;
  readonly weightKg: number;
  readonly reps: number;
  readonly e1rmKg: number;
  readonly unit: WeightUnit;
  readonly gymName?: string;
  /** Where the lift would land, when the board is loaded and the lifter is on boards. */
  readonly preview: RankPreview | null;
}

/**
 * The set as the form is filled in: the weight and reps that will be saved and ranked, the
 * estimated one-rep max for interest when there is more than one rep, and where the set would put
 * the lifter on the board.
 */
function SetPreviewCard({ liftType, weightKg, reps, e1rmKg, unit, gymName, preview }: SetPreviewCardProps) {
  const { colors, plates } = useTheme();
  const plate = plates[liftType];
  const at = gymName ? ` at ${gymName}` : '';
  let line: string | null = null;
  if (preview?.kind === 'record') {
    line = `That would take the ${BOARD_LABELS[liftType].toLowerCase()} record${at}.`;
  } else if (preview?.kind === 'place') {
    line = `That would put you ${ordinal(preview.rank)}${at}.`;
  } else if (preview?.kind === 'unchanged') {
    line = `Your best here is ${formatWeight(preview.bestKg, unit)}, so you stay ${ordinal(preview.rank)}.`;
  }
  const estimate = reps > 1 ? `Estimated max ${formatWeight(e1rmKg, unit)}` : null;
  const set = `${formatWeight(weightKg, unit)} × ${reps}`;
  return (
    <View
      accessible
      accessibilityLabel={`Your set: ${set}.${estimate ? ` ${estimate}.` : ''}${line ? ` ${line}` : ''}`}
      style={[styles.estimate, { backgroundColor: plate.tint }]}
    >
      <Text style={[styles.estimateLabel, { color: plate.onTint }]}>Your set</Text>
      <View style={styles.setRow}>
        <WeightText kg={weightKg} unit={unit} size={30} unitColor={plate.onTint} />
        <Text style={[styles.setReps, { color: colors.text }]}>× {reps}</Text>
      </View>
      {estimate ? <Text style={[styles.estimateLabel, { color: plate.onTint }]}>{estimate}</Text> : null}
      {line ? <Text style={[styles.estimateLine, { color: colors.text }]}>{line}</Text> : null}
    </View>
  );
}

/** What the user sees after logging: the set as saved, the new rank, and where to go next. */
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
  const { colors, plates } = useTheme();
  const { lift, rank } = result;
  const plate = plates[lift.liftType];
  const board = BOARD_LABELS[lift.liftType].toLowerCase();
  return (
    <Screen topBar={<SheetBar title="Lift logged" right={{ label: 'Done', onPress: close }} />}>
      <View style={[styles.hero, { backgroundColor: plate.tint }]}>
        <View style={styles.heroLift}>
          <LiftDisc lift={lift.liftType} size={40} />
          <Text style={[styles.heroText, styles.grow, { color: colors.text }]}>
            {BOARD_LABELS[lift.liftType]}: {formatWeight(lift.weightKg, unit)} × {lift.reps}
          </Text>
        </View>
        {rank !== null ? (
          <Text accessibilityRole="header" style={[styles.rank, { color: colors.text }]}>
            {rank === 1 ? `You hold the ${board} record` : `You're ${ordinal(rank)}`} at {lift.gymName ?? 'this gym'}
          </Text>
        ) : (
          <Text style={[styles.heroText, { color: plate.onTint }]}>
            You are hidden from leaderboards. Turn on &quot;Appear on gym leaderboards&quot; in Settings to compete.
          </Text>
        )}
        {lift.reps > 1 ? (
          <Text style={[styles.heroText, { color: plate.onTint }]}>Estimated max: {formatWeight(lift.e1rmKg, unit)}</Text>
        ) : null}
      </View>
      <PostIt liftId={lift.id} privateProfile={privateProfile} />
      <View style={styles.group}>
        <PrimaryButton label="See the board" variant="secondary" onPress={() => router.replace({ pathname: '/gyms/[id]', params: { id: lift.gymId } })} />
        <PrimaryButton label="Log another" variant="secondary" onPress={onAnother} />
      </View>
    </Screen>
  );
}

/**
 * "Post it": shares the lift on the feed as a record post, with the rank it reached, an optional
 * caption, and who sees it (everyone, on Nearby around the lift's gym, or followers only). Nothing
 * is posted unless the lifter taps the button.
 */
function PostIt({ liftId, privateProfile }: { readonly liftId: string; readonly privateProfile: boolean }) {
  const { colors } = useTheme();
  const [caption, setCaption] = useState('');
  const [picked, setPicked] = useState<PostAudience>('PUBLIC');
  const audience: PostAudience = privateProfile ? 'FOLLOWERS' : picked;
  const create = useCreatePost();
  if (create.isSuccess) {
    return (
      <View style={styles.group}>
        <Text style={{ color: colors.success, fontSize: 15, fontWeight: '600' }}>
          {create.data.audience === 'PUBLIC' ? 'Posted. It shows on Nearby and in your followers’ feeds.' : 'Posted to your followers’ feeds.'}
        </Text>
        <PrimaryButton label="See the post" variant="secondary" onPress={() => router.push({ pathname: '/posts/[id]', params: { id: create.data.id } })} />
      </View>
    );
  }
  const trimmed = caption.trim();
  return (
    <View style={styles.group}>
      <Text accessibilityRole="header" style={[styles.sectionTitle, { color: colors.text }]}>
        Share it
      </Text>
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
  group: { gap: 10 },
  label: { fontSize: 13, fontWeight: '600' },
  footnote: { fontSize: 12, lineHeight: 17 },
  estimate: { borderRadius: 20, padding: 16, gap: 4 },
  estimateLabel: { fontSize: 13, fontWeight: '600' },
  estimateLine: { fontSize: 15, lineHeight: 21, marginTop: 4 },
  setRow: { flexDirection: 'row', alignItems: 'baseline', gap: 8 },
  setReps: { fontSize: 22, fontWeight: '700' },
  hero: { borderRadius: 24, padding: 20, gap: 10 },
  heroLift: { flexDirection: 'row', alignItems: 'center', gap: 12 },
  heroText: { fontSize: 16, lineHeight: 22 },
  grow: { flex: 1 },
  rank: { fontSize: 26, lineHeight: 31, fontWeight: '800', letterSpacing: -0.4 },
  sectionTitle: { fontSize: 17, fontWeight: '700' },
});
