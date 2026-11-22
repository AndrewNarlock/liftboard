import { useState } from 'react';
import { StyleSheet, Text, TextInput, View } from 'react-native';

import { useTheme } from '@/theme';

/** Props for {@link BirthDateField}. */
export interface BirthDateFieldProps {
  /** The date as `YYYY-MM-DD`, or empty. */
  readonly value: string;
  /** Called with `YYYY-MM-DD` when all three parts are filled in, or `''` otherwise. */
  readonly onChange: (isoDate: string) => void;
  /** A problem to show under the field. */
  readonly error?: string;
}

function pad(value: string): string {
  return value.length === 1 ? `0${value}` : value;
}

/**
 * Birth date as three number boxes (day, month, year). Faster to type than scrolling a picker
 * back several decades, and it needs no extra native module.
 */
export function BirthDateField({ value, onChange, error }: BirthDateFieldProps) {
  const { colors, spacing, radius } = useTheme();
  const [initialYear = '', initialMonth = '', initialDay = ''] = value ? value.split('-') : [];
  const [day, setDay] = useState(initialDay);
  const [month, setMonth] = useState(initialMonth);
  const [year, setYear] = useState(initialYear);

  const update = (d: string, m: string, y: string) => {
    setDay(d);
    setMonth(m);
    setYear(y);
    onChange(d && m && y.length === 4 ? `${y}-${pad(m)}-${pad(d)}` : '');
  };
  const digits = (text: string) => text.replace(/\D/g, '');
  const box = [
    styles.box,
    {
      color: colors.text,
      backgroundColor: colors.surface,
      borderColor: error ? colors.danger : colors.border,
      borderRadius: radius.sm,
    },
  ];

  return (
    <View style={{ gap: spacing.xs }}>
      <Text style={[styles.label, { color: colors.text }]}>Date of birth</Text>
      <View style={[styles.row, { gap: spacing.sm }]}>
        <TextInput
          accessibilityLabel="Day of birth"
          placeholder="DD"
          placeholderTextColor={colors.textMuted}
          keyboardType="number-pad"
          maxLength={2}
          value={day}
          onChangeText={(t) => update(digits(t), month, year)}
          style={box}
        />
        <TextInput
          accessibilityLabel="Month of birth"
          placeholder="MM"
          placeholderTextColor={colors.textMuted}
          keyboardType="number-pad"
          maxLength={2}
          value={month}
          onChangeText={(t) => update(day, digits(t), year)}
          style={box}
        />
        <TextInput
          accessibilityLabel="Year of birth"
          placeholder="YYYY"
          placeholderTextColor={colors.textMuted}
          keyboardType="number-pad"
          maxLength={4}
          value={year}
          onChangeText={(t) => update(day, month, digits(t))}
          style={[box, styles.year]}
        />
      </View>
      {error ? (
        <Text style={{ color: colors.danger, fontSize: 13 }}>{error}</Text>
      ) : (
        <Text style={{ color: colors.textMuted, fontSize: 13 }}>
          You must be 18 or older. Only you can see this; others see your age group.
        </Text>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  label: { fontSize: 15, fontWeight: '600' },
  row: { flexDirection: 'row' },
  box: { minHeight: 48, borderWidth: 1, fontSize: 16, textAlign: 'center', width: 64 },
  year: { width: 88 },
});
