import { Text } from 'react-native';

import { formatWeightNumber, unitLabel, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

/** Props for {@link WeightText}. */
export interface WeightTextProps {
  /** The weight in kilograms. */
  readonly kg: number;
  /** The unit to show it in. */
  readonly unit: WeightUnit;
  /** Size of the number in points; the unit is about half as big. */
  readonly size?: number;
  /** Color of the number. Defaults to the text color. */
  readonly color?: string;
  /** Color of the unit. Defaults to the muted text color. */
  readonly unitColor?: string;
}

/**
 * A weight with a heavy number and a light, smaller unit, as on a scoreboard. Screen readers hear
 * it as one piece of text, for example "405 lb".
 */
export function WeightText({ kg, unit, size = 17, color, unitColor }: WeightTextProps) {
  const { colors } = useTheme();
  return (
    <Text style={{ color: color ?? colors.text, fontSize: size, fontWeight: '800', letterSpacing: size >= 28 ? -0.6 : 0 }}>
      {formatWeightNumber(kg, unit)}
      <Text style={{ color: unitColor ?? colors.textMuted, fontSize: Math.max(13, Math.round(size * 0.48)), fontWeight: '500', letterSpacing: 0 }}>
        {` ${unitLabel(unit)}`}
      </Text>
    </Text>
  );
}
