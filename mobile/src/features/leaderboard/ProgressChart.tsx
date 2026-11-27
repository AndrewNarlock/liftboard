import { StyleSheet, Text, View } from 'react-native';

import type { ProgressPoint } from '@/api/schema';
import { formatWeight, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

/** Props for {@link ProgressChart}. */
export interface ProgressChartProps {
  /** One lift's points, oldest first. */
  readonly points: readonly ProgressPoint[];
  readonly unit: WeightUnit;
}

const HEIGHT = 120;

/**
 * Bar heights for a set of values: the lowest value gets a fifth of the height and the highest the
 * full height, so small improvements stay visible.
 *
 * @param values the values, any order
 * @returns heights in the same order, between 0.2 and 1
 */
export function barHeights(values: readonly number[]): number[] {
  if (values.length === 0) {
    return [];
  }
  const min = Math.min(...values);
  const max = Math.max(...values);
  if (max === min) {
    return values.map(() => 1);
  }
  return values.map((v) => 0.2 + (0.8 * (v - min)) / (max - min));
}

/** A day as `27 Nov`. */
function shortDate(day: string): string {
  const [, month, date] = day.split('-').map(Number);
  const names = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  return `${date} ${names[(month ?? 1) - 1]}`;
}

/**
 * A simple bar chart of one lift's daily best estimated one-rep max over the last year. Drawn with
 * plain views, so it needs no chart library; screen readers get a one-sentence summary.
 */
export function ProgressChart({ points, unit }: ProgressChartProps) {
  const { colors, spacing } = useTheme();
  if (points.length === 0) {
    return <Text style={{ color: colors.textMuted }}>No lifts in the last year.</Text>;
  }
  const first = points[0]!;
  const last = points[points.length - 1]!;
  const heights = barHeights(points.map((p) => p.bestE1rmKg));
  const summary =
    points.length === 1
      ? `Progress: ${formatWeight(last.bestE1rmKg, unit)} on ${shortDate(last.day)}`
      : `Progress: from ${formatWeight(first.bestE1rmKg, unit)} on ${shortDate(first.day)} to ${formatWeight(last.bestE1rmKg, unit)} on ${shortDate(last.day)}`;
  return (
    <View accessible accessibilityLabel={summary} style={{ gap: spacing.xs }}>
      <View style={[styles.bars, { height: HEIGHT, gap: 2 }]}>
        {heights.map((h, i) => (
          <View key={points[i]!.day} style={[styles.bar, { height: h * HEIGHT, backgroundColor: colors.primary }]} />
        ))}
      </View>
      <View style={styles.axis}>
        <Text style={{ color: colors.textMuted, fontSize: 12 }}>{shortDate(first.day)}</Text>
        <Text style={{ color: colors.text, fontSize: 12, fontWeight: '600' }}>{formatWeight(last.bestE1rmKg, unit)}</Text>
        <Text style={{ color: colors.textMuted, fontSize: 12 }}>{shortDate(last.day)}</Text>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  bars: { flexDirection: 'row', alignItems: 'flex-end' },
  bar: { flex: 1, maxWidth: 24, borderTopLeftRadius: 3, borderTopRightRadius: 3 },
  axis: { flexDirection: 'row', justifyContent: 'space-between' },
});
