import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';

import type { WeightUnit } from '@/lib/units';
import { formatWeight } from '@/lib/units';
import { useTheme } from '@/theme';

import { BOARD_LABELS, LIFT_TYPES } from './labels';
import { useGymRecords } from './useLeaderboard';

/** Props for {@link GymRecordsSummary}. */
export interface GymRecordsSummaryProps {
  readonly gymId: string;
  readonly unit: WeightUnit;
}

/**
 * Who holds first place for each lift at a gym, for the map panel and the top of the gym page.
 * Records from the Unverified board are labeled as unverified (docs/PLAN.md section 13.10).
 */
export function GymRecordsSummary({ gymId, unit }: GymRecordsSummaryProps) {
  const { colors, spacing } = useTheme();
  const { data, isPending, isError } = useGymRecords(gymId);

  if (isPending) {
    return <ActivityIndicator accessibilityLabel="Loading records" color={colors.primary} />;
  }
  if (isError) {
    return <Text style={{ color: colors.textMuted }}>Records could not be loaded.</Text>;
  }
  if (data.records.length === 0) {
    return <Text style={{ color: colors.textMuted }}>No records here yet. Log a lift and be the first.</Text>;
  }
  return (
    <View accessibilityLabel="Record holders" style={{ gap: spacing.xs }}>
      {LIFT_TYPES.map((lift) => {
        const record = data.records.find((r) => r.liftType === lift);
        if (!record) {
          return null;
        }
        const name = record.lifter.displayName ?? record.lifter.username;
        return (
          <View key={lift} style={styles.row}>
            <Text style={[styles.lift, { color: colors.textMuted }]}>{BOARD_LABELS[lift]}</Text>
            <Text style={[styles.value, { color: colors.text }]} numberOfLines={1}>
              {formatWeight(record.e1rmKg, unit)} · {name}
              {record.tier === 'UNVERIFIED' ? <Text style={{ color: colors.textMuted }}> (unverified)</Text> : null}
            </Text>
          </View>
        );
      })}
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'baseline' },
  lift: { width: 120, fontSize: 14 },
  value: { flex: 1, fontSize: 14, fontWeight: '600' },
});
