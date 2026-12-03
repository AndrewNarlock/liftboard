import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';

import { WeightText } from '@/components/WeightText';
import { formatWeight, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { BOARD_LABELS, LIFT_TYPES } from './labels';
import { LiftDisc } from './LiftPicker';
import { useGymRecords } from './useLeaderboard';

/** Props for {@link GymRecordsSummary}. */
export interface GymRecordsSummaryProps {
  readonly gymId: string;
  readonly unit: WeightUnit;
  /** The signed-in lifter's username, so their own records read "You". */
  readonly viewerUsername?: string;
}

/**
 * Who holds first place for each lift at a gym, one column per lift under its plate, for the map
 * panel and the top of the gym page. Records from the Unverified board are labeled as unverified
 * (docs/PLAN.md section 13.10).
 */
export function GymRecordsSummary({ gymId, unit, viewerUsername }: GymRecordsSummaryProps) {
  const { colors } = useTheme();
  const { data, isPending, isError } = useGymRecords(gymId);

  if (isPending) {
    return <ActivityIndicator accessibilityLabel="Loading records" color={colors.textMuted} />;
  }
  if (isError) {
    return <Text style={[styles.note, { color: colors.textMuted }]}>Records could not be loaded.</Text>;
  }
  if (data.records.length === 0) {
    return <Text style={[styles.note, { color: colors.textMuted }]}>No records here yet. Log a lift and be the first.</Text>;
  }
  return (
    <View accessibilityLabel="Record holders" style={styles.grid}>
      {LIFT_TYPES.map((lift) => {
        const record = data.records.find((r) => r.liftType === lift);
        if (!record) {
          return (
            <View key={lift} accessible accessibilityLabel={`${BOARD_LABELS[lift]}: no record yet`} style={styles.cell}>
              <LiftDisc lift={lift} size={30} />
              <Text style={[styles.empty, { color: colors.textMuted }]}>None yet</Text>
            </View>
          );
        }
        const mine = viewerUsername !== undefined && record.lifter.username === viewerUsername;
        const name = mine ? 'You' : (record.lifter.displayName ?? record.lifter.username);
        const unverified = record.tier === 'UNVERIFIED';
        return (
          <View
            key={lift}
            accessible
            accessibilityLabel={`${BOARD_LABELS[lift]}: ${formatWeight(record.weightKg, unit)} × ${record.reps} by ${name}${unverified ? ', unverified' : ''}`}
            style={styles.cell}
          >
            <LiftDisc lift={lift} size={30} />
            <WeightText kg={record.weightKg} unit={unit} size={20} />
            <Text style={[styles.tier, { color: colors.textMuted }]}>× {record.reps}</Text>
            <Text numberOfLines={1} style={[styles.holder, { color: mine ? colors.text : colors.textMuted, fontWeight: mine ? '600' : '400' }]}>
              {name}
            </Text>
            {unverified ? <Text style={[styles.tier, { color: colors.textMuted }]}>unverified</Text> : null}
          </View>
        );
      })}
    </View>
  );
}

const styles = StyleSheet.create({
  grid: { flexDirection: 'row', gap: 8 },
  cell: { flex: 1, minWidth: 0, alignItems: 'flex-start', gap: 6 },
  holder: { fontSize: 13 },
  tier: { fontSize: 12, marginTop: -4 },
  empty: { fontSize: 13, marginTop: 2 },
  note: { fontSize: 15, lineHeight: 20 },
});
