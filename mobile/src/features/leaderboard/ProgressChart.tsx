import { StyleSheet, Text, View } from 'react-native';

import type { ProgressPoint } from '@/api/schema';
import { formatWeight, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

/** Props for {@link ProgressChart}. */
export interface ProgressChartProps {
  /** One lift's points, oldest first. */
  readonly points: readonly ProgressPoint[];
  readonly unit: WeightUnit;
  /** The bar color, such as the lift's plate color. Defaults to the text color. */
  readonly color?: string;
  /** Height in points. */
  readonly height?: number;
}

/** The most recent days drawn; older ones still count in the spoken summary. */
const MAX_BARS = 24;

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
 * A small bar chart of one lift's heaviest weight per day over the last year, sized to sit
 * in a lift tile. The latest day is drawn solid. Plain views, so it needs no chart library; screen
 * readers get a one-sentence summary instead.
 */
export function ProgressChart({ points, unit, color, height = 40 }: ProgressChartProps) {
  const { colors } = useTheme();
  if (points.length === 0) {
    return <Text style={[styles.empty, { color: colors.textMuted }]}>No lifts in the last year.</Text>;
  }
  const first = points[0]!;
  const last = points[points.length - 1]!;
  const shown = points.slice(-MAX_BARS);
  const heights = barHeights(shown.map((p) => p.bestWeightKg));
  const summary =
    points.length === 1
      ? `Progress: ${formatWeight(last.bestWeightKg, unit)} on ${shortDate(last.day)}`
      : `Progress: from ${formatWeight(first.bestWeightKg, unit)} on ${shortDate(first.day)} to ${formatWeight(last.bestWeightKg, unit)} on ${shortDate(last.day)}`;
  return (
    <View accessible accessibilityLabel={summary} style={[styles.bars, { height }]}>
      {heights.map((h, i) => (
        <View
          key={shown[i]!.day}
          style={[styles.bar, { height: Math.max(3, h * height), backgroundColor: color ?? colors.text, opacity: i === heights.length - 1 ? 1 : 0.45 }]}
        />
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  bars: { flexDirection: 'row', alignItems: 'flex-end', gap: 2 },
  bar: { flex: 1, maxWidth: 10, borderRadius: 2 },
  empty: { fontSize: 12 },
});
