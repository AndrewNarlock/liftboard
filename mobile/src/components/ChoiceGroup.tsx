import { Pressable, StyleSheet, Text, View } from 'react-native';

import { useTheme } from '@/theme';

/** One option of a {@link ChoiceGroup}. */
export interface Choice<T extends string> {
  readonly value: T;
  readonly label: string;
}

/** Props for {@link ChoiceGroup}. */
export interface ChoiceGroupProps<T extends string> {
  /** The group's label. */
  readonly label: string;
  /** The options, shown side by side. */
  readonly choices: readonly Choice<T>[];
  /** The selected value, or `null` for none. */
  readonly value: T | null;
  /** Called with the chosen value. */
  readonly onChange: (value: T) => void;
  /** A problem to show under the group. */
  readonly error?: string;
}

/** A row of mutually exclusive options, like a segmented control. Works with screen readers as radio buttons. */
export function ChoiceGroup<T extends string>({ label, choices, value, onChange, error }: ChoiceGroupProps<T>) {
  const { colors, spacing, radius } = useTheme();
  return (
    <View style={{ gap: spacing.xs }} accessibilityRole="radiogroup" accessibilityLabel={label}>
      <Text style={[styles.label, { color: colors.text }]}>{label}</Text>
      <View style={[styles.row, { gap: spacing.sm }]}>
        {choices.map((choice) => {
          const selected = choice.value === value;
          return (
            <Pressable
              key={choice.value}
              accessibilityRole="radio"
              accessibilityLabel={choice.label}
              accessibilityState={{ checked: selected }}
              onPress={() => onChange(choice.value)}
              style={[
                styles.option,
                {
                  borderRadius: radius.sm,
                  borderColor: selected ? colors.primary : colors.border,
                  backgroundColor: selected ? colors.primary : colors.surface,
                },
              ]}
            >
              <Text style={{ color: selected ? colors.onPrimary : colors.text, fontWeight: '600' }}>{choice.label}</Text>
            </Pressable>
          );
        })}
      </View>
      {error ? <Text style={{ color: colors.danger, fontSize: 13 }}>{error}</Text> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  label: { fontSize: 15, fontWeight: '600' },
  row: { flexDirection: 'row', flexWrap: 'wrap' },
  option: { minHeight: 44, paddingHorizontal: 16, justifyContent: 'center', borderWidth: 1 },
});
