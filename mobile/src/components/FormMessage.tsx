import { StyleSheet, Text, View } from 'react-native';

import { useTheme } from '@/theme';

/** Props for {@link FormMessage}. */
export interface FormMessageProps {
  /** The message; nothing is shown when it is empty. */
  readonly message?: string | null;
  /** `error` (danger color) or `info`. */
  readonly tone?: 'error' | 'info';
}

/** A message box for a whole form, such as "The email or password is incorrect". */
export function FormMessage({ message, tone = 'error' }: FormMessageProps) {
  const { colors, spacing, radius } = useTheme();
  if (!message) {
    return null;
  }
  const color = tone === 'error' ? colors.danger : colors.textMuted;
  return (
    <View
      accessibilityRole={tone === 'error' ? 'alert' : 'text'}
      accessibilityLiveRegion="polite"
      style={[styles.box, { borderColor: color, borderRadius: radius.sm, padding: spacing.md }]}
    >
      <Text style={{ color, fontSize: 15 }}>{message}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  box: { borderWidth: 1 },
});
