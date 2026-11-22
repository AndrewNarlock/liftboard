import { StyleSheet, Text, TextInput, type TextInputProps, View } from 'react-native';

import { useTheme } from '@/theme';

/** Props for {@link TextField}. */
export interface TextFieldProps extends Omit<TextInputProps, 'style' | 'onChange'> {
  /** The visible label, also announced by screen readers. */
  readonly label: string;
  /** The current value. */
  readonly value: string;
  /** Called with the new text. */
  readonly onChangeText: (text: string) => void;
  /** A problem with the value, shown under the field in the danger color. */
  readonly error?: string;
  /** Extra guidance shown under the field when there is no error. */
  readonly hint?: string;
}

/** A labelled text input with room for a hint or an error. */
export function TextField({ label, value, onChangeText, error, hint, ...input }: TextFieldProps) {
  const { colors, spacing, radius } = useTheme();
  return (
    <View style={{ gap: spacing.xs }}>
      <Text style={[styles.label, { color: colors.text }]}>{label}</Text>
      <TextInput
        accessibilityLabel={label}
        accessibilityHint={error ?? hint}
        value={value}
        onChangeText={onChangeText}
        placeholderTextColor={colors.textMuted}
        style={[
          styles.input,
          {
            color: colors.text,
            backgroundColor: colors.surface,
            borderColor: error ? colors.danger : colors.border,
            borderRadius: radius.sm,
            paddingHorizontal: spacing.md,
          },
        ]}
        {...input}
      />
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
  label: { fontSize: 15, fontWeight: '600' },
  input: { minHeight: 48, borderWidth: 1, fontSize: 16 },
  note: { fontSize: 13 },
});
