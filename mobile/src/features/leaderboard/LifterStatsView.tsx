import { router } from 'expo-router';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import type { LiftBest, ProgressPoint } from '@/api/schema';
import { Icon } from '@/components/Icon';
import { PrimaryButton } from '@/components/PrimaryButton';
import { WeightText } from '@/components/WeightText';
import { submitMessage } from '@/lib/forms';
import { formatWeight, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { BOARD_CHOICES, BOARD_LABELS, LIFT_TYPES, type LiftType } from './labels';
import { LiftDisc } from './LiftPicker';
import { ProgressChart } from './ProgressChart';
import { useLifterStats } from './useLeaderboard';

/** Props for {@link LifterStatsView}. */
export interface LifterStatsViewProps {
  readonly username: string;
  readonly unit: WeightUnit;
  /** Shows a "Log a lift" button when there are no lifts yet, on the lifter's own profile. */
  readonly onLogLift?: () => void;
}

/** The short name of each lift, for the tiles. */
const SHORT_NAMES = Object.fromEntries(BOARD_CHOICES.map((choice) => [choice.value, choice.label])) as Record<LiftType, string>;

/**
 * A lifter's stats: a tile per lift with the heaviest lift and a year of progress, the
 * total when squat, bench and deadlift are all logged, and the gyms where they hold records.
 * Verified and Unverified bests are labeled separately.
 */
export function LifterStatsView({ username, unit, onLogLift }: LifterStatsViewProps) {
  const { colors } = useTheme();
  const { data, error, isPending } = useLifterStats(username);

  if (isPending) {
    return <ActivityIndicator accessibilityLabel="Loading lift stats" color={colors.text} />;
  }
  if (error) {
    return (
      <Text style={[styles.text, { color: colors.textMuted }]}>
        {error.status === 403 ? 'This profile is private.' : submitMessage(error)}
      </Text>
    );
  }

  const bestOf = (lift: LiftType): LiftBest | undefined =>
    data.bests.filter((b) => b.liftType === lift).reduce<LiftBest | undefined>((top, b) => (!top || heavier(b, top) ? b : top), undefined);
  const squat = bestOf('SQUAT');
  const bench = bestOf('BENCH');
  const deadlift = bestOf('DEADLIFT');

  return (
    <View style={styles.column}>
      {data.bests.length === 0 ? (
        <View style={[styles.empty, { backgroundColor: colors.fill }]}>
          <Text style={[styles.text, { color: colors.textMuted }]}>No lifts logged yet.</Text>
          {onLogLift ? <PrimaryButton label="Log a lift" size="sm" onPress={onLogLift} /> : null}
        </View>
      ) : null}
      {data.bests.length > 0 || data.progress.length > 0 ? (
        <View style={styles.grid}>
          {LIFT_TYPES.map((lift) => (
            <LiftTile
              key={lift}
              lift={lift}
              best={bestOf(lift)}
              verifiedBest={data.bests.find((b) => b.liftType === lift && b.tier === 'VERIFIED')}
              points={data.progress.filter((p) => p.liftType === lift)}
              holdsRecord={data.records.some((r) => r.liftType === lift)}
              unit={unit}
            />
          ))}
        </View>
      ) : null}
      {squat && bench && deadlift ? (
        <View
          accessible
          accessibilityLabel={`Total ${formatWeight(squat.weightKg + bench.weightKg + deadlift.weightKg, unit)}`}
          style={[styles.total, { borderColor: colors.border }]}
        >
          <View style={styles.grow}>
            <Text style={[styles.totalName, { color: colors.text }]}>Total</Text>
            <Text style={[styles.small, { color: colors.textMuted }]}>Squat, bench and deadlift</Text>
          </View>
          <WeightText kg={squat.weightKg + bench.weightKg + deadlift.weightKg} unit={unit} size={24} />
        </View>
      ) : null}

      <View style={styles.section}>
        <Text accessibilityRole="header" style={[styles.heading, { color: colors.text }]}>
          Gym records
        </Text>
        {data.records.length === 0 ? <Text style={[styles.text, { color: colors.textMuted }]}>No gym records yet.</Text> : null}
        <View>
          {data.records.map((record) => (
            <Pressable
              key={`${record.gymId}-${record.liftType}-${record.tier}`}
              accessibilityRole="button"
              accessibilityLabel={`${BOARD_LABELS[record.liftType]} record at ${record.gymName ?? 'a gym'}`}
              onPress={() => router.push({ pathname: '/gyms/[id]', params: { id: record.gymId } })}
              style={({ pressed }) => [styles.record, { borderBottomColor: colors.divider, opacity: pressed ? 0.7 : 1 }]}
            >
              <LiftDisc lift={record.liftType} size={28} />
              <View style={styles.grow}>
                <Text numberOfLines={1} style={[styles.recordGym, { color: colors.text }]}>
                  {record.gymName ?? 'A gym'}
                </Text>
                <Text style={[styles.small, { color: colors.textMuted }]}>
                  {BOARD_LABELS[record.liftType]}
                  {record.tier === 'UNVERIFIED' ? ', unverified' : ''}
                </Text>
              </View>
              <WeightText kg={record.weightKg} unit={unit} size={16} />
              <Icon name="chevron-right" color={colors.textMuted} size={18} />
            </Pressable>
          ))}
        </View>
      </View>
    </View>
  );
}

/** Props for {@link LiftTile}. */
interface LiftTileProps {
  readonly lift: LiftType;
  /** The best of any tier, if the lift was logged. */
  readonly best?: LiftBest;
  /** The best verified lift, shown too when the overall best is unverified. */
  readonly verifiedBest?: LiftBest;
  readonly points: readonly ProgressPoint[];
  readonly holdsRecord: boolean;
  readonly unit: WeightUnit;
}

/** One lift: its plate, its best, and a small chart of the last year. */
function LiftTile({ lift, best, verifiedBest, points, holdsRecord, unit }: LiftTileProps) {
  const { colors, plates } = useTheme();
  const verified = best?.tier === 'VERIFIED';
  return (
    <View style={[styles.tile, { backgroundColor: colors.fill }]}>
      <View style={styles.tileHead}>
        <LiftDisc lift={lift} size={22} />
        <Text style={[styles.tileName, { color: colors.text }]}>{SHORT_NAMES[lift]}</Text>
        {holdsRecord ? (
          <View accessible accessibilityLabel="Holds a gym record" style={styles.badge}>
            <Icon name="trophy" color={colors.text} size={14} />
            <Text style={[styles.badgeText, { color: colors.text }]}>Record</Text>
          </View>
        ) : null}
      </View>
      {best ? (
        <View style={styles.tileBody}>
          <WeightText kg={best.weightKg} unit={unit} size={26} />
          <Text style={[styles.small, { color: colors.textMuted }]}>
            × {best.reps}
            {best.reps > 1 ? ` · est. ${formatWeight(best.e1rmKg, unit)}` : ''}
          </Text>
          <Text style={[styles.small, { color: verified ? colors.success : colors.textMuted }]}>{verified ? '✓ Verified' : 'Unverified'}</Text>
          {!verified && verifiedBest ? (
            <Text style={[styles.small, { color: colors.success }]}>
              ✓ Verified best {formatWeight(verifiedBest.weightKg, unit)} × {verifiedBest.reps}
            </Text>
          ) : null}
        </View>
      ) : (
        <Text style={[styles.small, styles.tileBody, { color: colors.textMuted }]}>No lifts yet</Text>
      )}
      {best || points.length > 0 ? <ProgressChart points={points} unit={unit} color={plates[lift].line} height={32} /> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  column: { gap: 16 },
  grow: { flex: 1, minWidth: 0 },
  text: { fontSize: 15, lineHeight: 21 },
  small: { fontSize: 12, lineHeight: 16 },
  empty: { borderRadius: 18, padding: 16, gap: 12 },
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: 10 },
  tile: { flexBasis: '47%', flexGrow: 1, borderRadius: 18, padding: 14, gap: 10 },
  tileHead: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  tileName: { flex: 1, fontSize: 14, fontWeight: '600' },
  tileBody: { gap: 2 },
  badge: { flexDirection: 'row', alignItems: 'center', gap: 3 },
  badgeText: { fontSize: 12, fontWeight: '600' },
  total: { flexDirection: 'row', alignItems: 'center', gap: 12, borderWidth: 1.5, borderRadius: 18, padding: 14 },
  totalName: { fontSize: 16, fontWeight: '700' },
  section: { gap: 4 },
  heading: { fontSize: 17, fontWeight: '700', marginBottom: 4 },
  record: { flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 60, paddingVertical: 10, borderBottomWidth: StyleSheet.hairlineWidth },
  recordGym: { fontSize: 16, fontWeight: '600' },
});

/** Whether a best ranks above another: a heavier weight, or the same weight for more reps. */
function heavier(a: LiftBest, b: LiftBest): boolean {
  return a.weightKg > b.weightKg || (a.weightKg === b.weightKg && a.reps > b.reps);
}
