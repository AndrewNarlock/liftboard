import { router } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import type { LiftBest } from '@/api/schema';
import { ChoiceGroup } from '@/components/ChoiceGroup';
import { formatWeight, type WeightUnit } from '@/lib/units';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { BOARD_LABELS, LIFT_TYPES, type LiftType } from './labels';
import { ProgressChart } from './ProgressChart';
import { useLifterStats } from './useLeaderboard';

/** Props for {@link LifterStatsView}. */
export interface LifterStatsViewProps {
  readonly username: string;
  readonly unit: WeightUnit;
}

/**
 * A lifter's stats: best of each lift (Verified and Unverified bests labeled separately), the gyms
 * where they hold records, and a progress chart per lift.
 */
export function LifterStatsView({ username, unit }: LifterStatsViewProps) {
  const { colors, spacing, radius } = useTheme();
  const { data, error, isPending } = useLifterStats(username);
  const [chartLift, setChartLift] = useState<LiftType>('SQUAT');

  if (isPending) {
    return <ActivityIndicator accessibilityLabel="Loading lift stats" color={colors.primary} />;
  }
  if (error) {
    return (
      <Text style={{ color: colors.textMuted }}>
        {error.status === 403 ? 'This profile is private.' : submitMessage(error)}
      </Text>
    );
  }

  const card = { borderColor: colors.border, borderRadius: radius.md, padding: spacing.md, gap: spacing.sm, backgroundColor: colors.surface };
  const bests = LIFT_TYPES.flatMap((lift) => data.bests.filter((b) => b.liftType === lift));
  return (
    <View style={{ gap: spacing.md }}>
      <View style={[styles.card, card]}>
        <Text accessibilityRole="header" style={[styles.heading, { color: colors.text }]}>
          Best lifts
        </Text>
        {bests.length === 0 ? <Text style={{ color: colors.textMuted }}>No lifts logged yet.</Text> : null}
        {bests.map((best) => (
          <BestRow key={`${best.liftType}-${best.tier}`} best={best} unit={unit} />
        ))}
      </View>

      <View style={[styles.card, card]}>
        <Text accessibilityRole="header" style={[styles.heading, { color: colors.text }]}>
          Gym records
        </Text>
        {data.records.length === 0 ? <Text style={{ color: colors.textMuted }}>No gym records yet.</Text> : null}
        {data.records.map((record) => (
          <Pressable
            key={`${record.gymId}-${record.liftType}-${record.tier}`}
            accessibilityRole="button"
            accessibilityLabel={`${BOARD_LABELS[record.liftType]} record at ${record.gymName ?? 'a gym'}`}
            onPress={() => router.push({ pathname: '/gyms/[id]', params: { id: record.gymId } })}
          >
            <Text style={{ color: colors.text }}>
              <Text style={{ fontWeight: '600' }}>{BOARD_LABELS[record.liftType]}</Text> at {record.gymName ?? 'a gym'} ·{' '}
              {formatWeight(record.e1rmKg, unit)}
              {record.tier === 'UNVERIFIED' ? <Text style={{ color: colors.textMuted }}> (unverified)</Text> : null}
            </Text>
          </Pressable>
        ))}
      </View>

      <View style={[styles.card, card]}>
        <Text accessibilityRole="header" style={[styles.heading, { color: colors.text }]}>
          Progress
        </Text>
        <ChoiceGroup<LiftType>
          label="Lift"
          choices={LIFT_TYPES.map((lift) => ({ value: lift, label: lift === 'OHP' ? 'OHP' : BOARD_LABELS[lift] }))}
          value={chartLift}
          onChange={setChartLift}
        />
        <ProgressChart points={data.progress.filter((p) => p.liftType === chartLift)} unit={unit} />
        <Text style={{ color: colors.textMuted, fontSize: 12 }}>Best estimated one-rep max per day, last 12 months.</Text>
      </View>
    </View>
  );
}

function BestRow({ best, unit }: { readonly best: LiftBest; readonly unit: WeightUnit }) {
  const { colors } = useTheme();
  return (
    <View style={styles.best}>
      <View style={styles.bestName}>
        <Text style={{ color: colors.text, fontWeight: '600' }}>{BOARD_LABELS[best.liftType]}</Text>
        <Text style={{ color: best.tier === 'VERIFIED' ? colors.success : colors.textMuted, fontSize: 12 }}>
          {best.tier === 'VERIFIED' ? '✓ Verified' : 'Unverified'}
        </Text>
      </View>
      <View style={styles.bestValue}>
        <Text style={{ color: colors.text, fontWeight: '700' }}>{formatWeight(best.e1rmKg, unit)}</Text>
        <Text style={{ color: colors.textMuted, fontSize: 12 }}>
          {formatWeight(best.weightKg, unit)} × {best.reps}
          {best.gymName ? ` at ${best.gymName}` : ''}
        </Text>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  card: { borderWidth: 1 },
  heading: { fontSize: 18, fontWeight: '700' },
  best: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
  bestName: { flexShrink: 1 },
  bestValue: { alignItems: 'flex-end', flexShrink: 1 },
});
