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
  const error = tone === 'error';
  return (
    <View
      accessibilityRole={error ? 'alert' : 'text'}
      accessibilityLiveRegion="polite"
      style={[styles.box, { backgroundColor: error ? colors.dangerTint : colors.fill, borderRadius: radius.md, padding: spacing.md }]}
    >
      <Text style={{ color: error ? colors.danger : colors.text, fontSize: 15, lineHeight: 21 }}>{message}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  box: { alignSelf: 'stretch' },
});
