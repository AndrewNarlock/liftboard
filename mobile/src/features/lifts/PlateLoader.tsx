import { StyleSheet, Text, View } from 'react-native';

import type { WeightUnit } from '@/lib/units';
import { PLATE_GREEN, useTheme } from '@/theme';

import { describePlates, platesPerSide, type Plate } from './plates';

/** How tall each plate is drawn, in points, by its weight. */
const PLATE_HEIGHTS: Readonly<Record<WeightUnit, Readonly<Record<number, number>>>> = {
  KG: { 25: 60, 20: 56, 15: 48, 10: 40, 5: 30, 2.5: 24, 1.25: 20 },
  LB: { 45: 56, 35: 50, 25: 42, 10: 32, 5: 26, 2.5: 20 },
};

/** Props for {@link PlateLoader}. */
export interface PlateLoaderProps {
  /** The weight on the bar in the user's unit, or `null` when none is typed. */
  readonly weight: number | null;
  readonly unit: WeightUnit;
}

/**
 * Draws one side of the bar with the plates that make the weight, so a lifter can check what they
 * loaded. Shows nothing when standard plates cannot make the weight exactly.
 */
export function PlateLoader({ weight, unit }: PlateLoaderProps) {
  const { colors, plates: liftColors } = useTheme();
  const plates = weight === null ? null : platesPerSide(weight, unit);
  if (plates === null) {
    return null;
  }
  const paint: Readonly<Record<Plate['color'], string>> = {
    red: liftColors.DEADLIFT.color,
    blue: liftColors.SQUAT.color,
    yellow: liftColors.BENCH.color,
    green: PLATE_GREEN,
    white: '#F2F3F1',
    black: '#2B2E34',
    silver: '#B9BEC5',
  };
  const description = plates.length === 0 ? 'Just the bar' : `Each side: ${describePlates(plates, unit)}`;
  return (
    <View accessible accessibilityLabel={description} style={styles.loader}>
      <View style={styles.drawing}>
        <View style={[styles.sleeve, { backgroundColor: colors.border }]} />
        <View style={[styles.collar, { backgroundColor: colors.textMuted }]} />
        {plates.map((plate, index) => (
          <View
            key={`${plate.weight}-${index}`}
            style={[
              styles.plate,
              {
                height: PLATE_HEIGHTS[unit][plate.weight] ?? 20,
                width: plate.weight >= (unit === 'KG' ? 10 : 25) ? 12 : 8,
                backgroundColor: paint[plate.color],
              },
            ]}
          />
        ))}
      </View>
      <Text style={[styles.text, { color: colors.textMuted }]}>{description}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  loader: { flexDirection: 'row', alignItems: 'center', gap: 14, minHeight: 64 },
  drawing: { flexDirection: 'row', alignItems: 'center', gap: 2, minWidth: 96, paddingRight: 18 },
  sleeve: { position: 'absolute', left: 0, right: 0, height: 6, borderRadius: 3 },
  collar: { width: 6, height: 20, borderRadius: 2, marginRight: 2 },
  plate: { borderRadius: 3, borderWidth: 1, borderColor: 'rgba(0, 0, 0, 0.2)' },
  text: { flex: 1, fontSize: 14, lineHeight: 19 },
});
