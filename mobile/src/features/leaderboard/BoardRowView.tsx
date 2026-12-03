import { router } from 'expo-router';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import type { BoardRow } from '@/api/schema';
import { Avatar } from '@/components/Avatar';
import { WeightText } from '@/components/WeightText';
import { DIVISION_LABELS } from '@/lib/divisions';
import { formatWeight, formatWeightNumber, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { bracketLabel, type BoardType } from './labels';

/** Props for {@link BoardRowView}. */
export interface BoardRowViewProps {
  readonly row: BoardRow;
  readonly unit: WeightUnit;
  /** The board the row is on, which colors the signed-in lifter's own row. Neutral when left out. */
  readonly board?: BoardType;
}

/**
 * One row of a board: rank, lifter, bracket and the weight lifted, which is what boards rank by.
 * Single-lift rows show the reps under it (and the estimated max for more than one rep); total
 * rows show the three parts. The signed-in lifter's row is tinted with
 * the lift's plate color. Tapping a row opens the lifter's profile, unless the server says it
 * would not open (a blocked lifter keeps their row but has no link).
 */
export function BoardRowView({ row, unit, board = 'TOTAL' }: BoardRowViewProps) {
  const { colors, plates } = useTheme();
  const plate = plates[board];
  const name = row.lifter.displayName ?? row.lifter.username;
  const meta = [DIVISION_LABELS[row.division], bracketLabel(row)].filter(Boolean).join(', ');
  const detail = rowDetail(row, unit);
  // Someone else's lift can be reported from its row (a long press), even when the profile does not open.
  const reportable = row.liftId != null && !row.isViewer;
  const reportLift = () =>
    router.push({ pathname: '/report', params: { targetType: 'LIFT', targetId: row.liftId as string } });
  return (
    <Pressable
      accessibilityRole={row.lifter.canOpenProfile ? 'button' : 'text'}
      accessibilityLabel={`${row.rank}. ${name}${row.isViewer ? ' (you)' : ''}, ${formatWeight(row.scoreKg, unit)}`}
      accessibilityHint={reportable ? 'Long press to report this lift' : undefined}
      accessibilityActions={reportable ? [{ name: 'report', label: 'Report this lift' }] : undefined}
      onAccessibilityAction={(event) => {
        if (event.nativeEvent.actionName === 'report') {
          reportLift();
        }
      }}
      onLongPress={reportable ? reportLift : undefined}
      onPress={
        row.lifter.canOpenProfile
          ? () => router.push({ pathname: '/users/[username]', params: { username: row.lifter.username } })
          : undefined
      }
      style={({ pressed }) => [
        styles.row,
        row.isViewer ? [styles.mine, { backgroundColor: plate.tint }] : { borderBottomColor: colors.divider, borderBottomWidth: StyleSheet.hairlineWidth },
        { opacity: pressed ? 0.7 : 1 },
      ]}
    >
      <Text style={[styles.rank, { color: row.rank <= 3 || row.isViewer ? colors.text : colors.textMuted }]}>{row.rank}</Text>
      <Avatar
        url={row.lifter.avatarUrl}
        name={name}
        size={38}
        tone={row.isViewer ? { background: plate.color, text: plate.on } : undefined}
      />
      <View style={styles.middle}>
        <Text numberOfLines={1} style={[styles.name, { color: colors.text, fontWeight: row.isViewer ? '700' : '500' }]}>
          {row.isViewer ? 'You' : name}
        </Text>
        {meta ? (
          <Text numberOfLines={1} style={[styles.meta, { color: row.isViewer ? plate.onTint : colors.textMuted }]}>
            {meta}
          </Text>
        ) : null}
      </View>
      <View style={styles.right}>
        <WeightText kg={row.scoreKg} unit={unit} size={17} unitColor={row.isViewer ? plate.onTint : undefined} />
        {detail ? <Text style={[styles.meta, { color: row.isViewer ? plate.onTint : colors.textMuted }]}>{detail}</Text> : null}
      </View>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 64, paddingVertical: 10, paddingHorizontal: 4 },
  mine: { borderRadius: 16, paddingHorizontal: 12 },
  rank: { width: 26, textAlign: 'center', fontSize: 17, fontWeight: '700' },
  middle: { flex: 1, minWidth: 0 },
  name: { fontSize: 16 },
  meta: { fontSize: 13, marginTop: 2 },
  right: { alignItems: 'flex-end' },
});

/**
 * The small text under a row's weight: on single-lift boards the reps and, for more than one rep,
 * the estimated one-rep max for interest; on the total board the three lifts behind it.
 *
 * @param row a board row
 * @param unit the viewer's unit
 * @returns for example `× 1`, `× 2 · est. 336`, or `200 + 140 + 250`; empty when nothing applies
 */
export function rowDetail(row: BoardRow, unit: WeightUnit): string {
  if (row.reps != null) {
    const estimate = row.reps > 1 && row.e1rmKg != null ? ` · est. ${formatWeightNumber(row.e1rmKg, unit)}` : '';
    return `× ${row.reps}${estimate}`;
  }
  if (row.squatKg != null && row.benchKg != null && row.deadliftKg != null) {
    return [row.squatKg, row.benchKg, row.deadliftKg].map((kg) => formatWeightNumber(kg, unit)).join(' + ');
  }
  return '';
}
