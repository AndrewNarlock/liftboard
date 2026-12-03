import { StyleSheet, Text, TextInput, View } from 'react-native';

import { useTheme } from '@/theme';

import { IconButton } from './IconButton';

/** Props for {@link NumberStepper}. */
export interface NumberStepperProps {
  /** The short label above the field, such as "Weight". */
  readonly label: string;
  /** What screen readers call the number field, such as "Weight (kg)". Defaults to the label. */
  readonly inputLabel?: string;
  /** The typed value. */
  readonly value: string;
  readonly onChangeText: (text: string) => void;
  /** How much the minus and plus buttons change the value. */
  readonly step: number;
  readonly min: number;
  readonly max: number;
  /** Where plus starts when the field is empty, such as an empty bar. Defaults to `min`. */
  readonly start?: number;
  /** A unit shown after the number, such as "kg". */
  readonly unit?: string;
  /** Allows a decimal point, for weights. */
  readonly decimal?: boolean;
  /** What the buttons do, for screen readers, such as "Less weight" and "More weight". */
  readonly decreaseLabel: string;
  readonly increaseLabel: string;
  /** Extra guidance shown under the field when there is no error. */
  readonly hint?: string;
  readonly error?: string;
}

/**
 * Steps a value up or down from the value typed. Without a number, plus starts at `start` and
 * minus does nothing.
 *
 * @returns the new value as text, for example `142.5`
 */
export function stepValue(value: string, direction: 1 | -1, step: number, min: number, max: number, start = min): string {
  const current = Number(value.trim().replace(',', '.'));
  if (value.trim() === '' || !Number.isFinite(current)) {
    return direction === 1 ? String(start) : value;
  }
  const next = Math.min(max, Math.max(min, current + direction * step));
  return String(Math.round(next * 100) / 100);
}

/**
 * A large number field with minus and plus buttons on either side, for values people nudge up and
 * down, such as the weight on the bar and the reps. The number can still be typed.
 */
export function NumberStepper({
  label,
  inputLabel,
  value,
  onChangeText,
  step,
  min,
  max,
  start,
  unit,
  decimal = false,
  decreaseLabel,
  increaseLabel,
  hint,
  error,
}: NumberStepperProps) {
  const { colors } = useTheme();
  return (
    <View style={styles.field}>
      <Text style={[styles.label, { color: colors.textMuted }]}>{label}</Text>
      <View style={[styles.box, { backgroundColor: colors.fill, borderColor: error ? colors.danger : 'transparent' }]}>
        <IconButton icon="minus" label={decreaseLabel} variant="floating" onPress={() => onChangeText(stepValue(value, -1, step, min, max, start))} />
        <View style={styles.middle}>
          <TextInput
            accessibilityLabel={inputLabel ?? label}
            accessibilityHint={error ?? hint}
            value={value}
            onChangeText={onChangeText}
            keyboardType={decimal ? 'decimal-pad' : 'number-pad'}
            placeholder="0"
            placeholderTextColor={colors.textMuted}
            selectTextOnFocus
            maxLength={6}
            style={[styles.input, { color: colors.text }]}
          />
          {unit ? <Text style={[styles.unit, { color: colors.textMuted }]}>{unit}</Text> : null}
        </View>
        <IconButton icon="plus" label={increaseLabel} variant="floating" onPress={() => onChangeText(stepValue(value, 1, step, min, max, start))} />
      </View>
      {error ? (
        <Text accessibilityLiveRegion="polite" style={[styles.note, { color: colors.danger }]}>
          {error}
        </Text>
      ) : hint ? (
        <Text style={[styles.note, { color: colors.textMuted }]}>{hint}</Text>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  field: { gap: 6 },
  label: { fontSize: 13, fontWeight: '600' },
  box: { flexDirection: 'row', alignItems: 'center', borderRadius: 18, borderWidth: 1.5, padding: 10 },
  middle: { flex: 1, flexDirection: 'row', alignItems: 'baseline', justifyContent: 'center', gap: 6 },
  input: { minWidth: 60, fontSize: 34, fontWeight: '800', letterSpacing: -0.6, textAlign: 'center', paddingVertical: 4 },
  unit: { fontSize: 17, fontWeight: '500' },
  note: { fontSize: 13, lineHeight: 18 },
});
