import { router } from 'expo-router';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import type { BoardRow } from '@/api/schema';
import { Avatar } from '@/components/Avatar';
import { DIVISION_LABELS } from '@/lib/divisions';
import { formatWeight, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { bracketLabel } from './labels';

/** Props for {@link BoardRowView}. */
export interface BoardRowViewProps {
  readonly row: BoardRow;
  readonly unit: WeightUnit;
}

/**
 * One row of a board: rank, lifter, bracket and score. Single-lift rows show the weight and reps
 * behind the estimate; total rows show the three parts. Tapping a row opens the lifter's profile,
 * unless the server says it would not open (a blocked lifter keeps their row but has no link).
 */
export function BoardRowView({ row, unit }: BoardRowViewProps) {
  const { colors, spacing, radius } = useTheme();
  const name = row.lifter.displayName ?? row.lifter.username;
  const bracket = bracketLabel(row);
  const detail =
    row.weightKg != null && row.reps != null
      ? `${formatWeight(row.weightKg, unit)} × ${row.reps}`
      : row.squatKg != null && row.benchKg != null && row.deadliftKg != null
        ? `${formatWeight(row.squatKg, unit)} + ${formatWeight(row.benchKg, unit)} + ${formatWeight(row.deadliftKg, unit)}`
        : '';
  const meta = [DIVISION_LABELS[row.division], bracket].filter(Boolean).join(' · ');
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
      style={[
        styles.row,
        {
          gap: spacing.sm,
          padding: spacing.sm,
          borderRadius: radius.sm,
          borderColor: row.isViewer ? colors.primary : colors.border,
          backgroundColor: colors.surface,
        },
      ]}
    >
      <Text style={[styles.rank, { color: row.rank <= 3 ? colors.primary : colors.textMuted }]}>{row.rank}</Text>
      <Avatar url={row.lifter.avatarUrl} name={name} size={36} />
      <View style={styles.middle}>
        <Text numberOfLines={1} style={[styles.name, { color: colors.text }]}>
          {name}
          {row.isViewer ? ' (you)' : ''}
        </Text>
        <Text numberOfLines={1} style={{ color: colors.textMuted, fontSize: 13 }}>
          {meta}
        </Text>
      </View>
      <View style={styles.right}>
        <Text style={[styles.score, { color: colors.text }]}>{formatWeight(row.scoreKg, unit)}</Text>
        {detail ? <Text style={{ color: colors.textMuted, fontSize: 12 }}>{detail}</Text> : null}
      </View>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', borderWidth: 1, minHeight: 56 },
  rank: { width: 28, textAlign: 'center', fontSize: 16, fontWeight: '700' },
  middle: { flex: 1 },
  name: { fontSize: 16, fontWeight: '600' },
  right: { alignItems: 'flex-end' },
  score: { fontSize: 16, fontWeight: '700' },
});
