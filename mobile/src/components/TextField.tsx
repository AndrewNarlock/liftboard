import { useState } from 'react';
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
export function TextField({ label, value, onChangeText, error, hint, onFocus, onBlur, ...input }: TextFieldProps) {
  const { colors, spacing } = useTheme();
  const [focused, setFocused] = useState(false);
  const outline = error ? colors.danger : focused ? colors.primary : 'transparent';
  return (
    <View style={{ gap: 6 }}>
      <Text style={[styles.label, { color: colors.textMuted }]}>{label}</Text>
      <TextInput
        accessibilityLabel={label}
        accessibilityHint={error ?? hint}
        value={value}
        onChangeText={onChangeText}
        placeholderTextColor={colors.textMuted}
        selectionColor={colors.primary}
        keyboardAppearance="default"
        onFocus={(event) => {
          setFocused(true);
          onFocus?.(event);
        }}
        onBlur={(event) => {
          setFocused(false);
          onBlur?.(event);
        }}
        style={[
          styles.input,
          {
            color: colors.text,
            backgroundColor: colors.fill,
            borderColor: outline,
            paddingHorizontal: spacing.md,
          },
          input.multiline ? styles.multiline : null,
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
  label: { fontSize: 13, fontWeight: '600' },
  input: { minHeight: 50, borderRadius: 14, borderWidth: 1.5, fontSize: 16 },
  multiline: { minHeight: 96, paddingTop: 14, paddingBottom: 14, textAlignVertical: 'top' },
  note: { fontSize: 13, lineHeight: 18 },
});
