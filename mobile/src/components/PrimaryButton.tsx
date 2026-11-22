import { ActivityIndicator, Pressable, StyleSheet, Text } from 'react-native';

import { useTheme } from '@/theme';

/** Props for {@link PrimaryButton}. */
export interface PrimaryButtonProps {
  /** The text on the button; also what screen readers announce. */
  readonly label: string;
  /** Called when the button is pressed. */
  readonly onPress: () => void;
  /** Greys the button out and ignores presses. */
  readonly disabled?: boolean;
  /** Shows a spinner and ignores presses while an action runs. */
  readonly loading?: boolean;
  /** `primary` (filled), `secondary` (outlined) or `danger` (destructive actions). */
  readonly variant?: 'primary' | 'secondary' | 'danger';
}

/**
 * The app's button.
 *
 * It is at least 48 points tall, the minimum comfortable touch target on both platforms.
 */
export function PrimaryButton({ label, onPress, disabled = false, loading = false, variant = 'primary' }: PrimaryButtonProps) {
  const { colors, spacing, radius } = useTheme();
  const inactive = disabled || loading;
  const background = variant === 'primary' ? colors.primary : variant === 'danger' ? colors.danger : 'transparent';
  const foreground = variant === 'secondary' ? colors.primary : colors.onPrimary;
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={label}
      accessibilityState={{ disabled: inactive, busy: loading }}
      disabled={inactive}
      onPress={onPress}
      style={({ pressed }) => [
        styles.button,
        {
          backgroundColor: background,
          borderColor: variant === 'secondary' ? colors.border : background,
          borderRadius: radius.md,
          paddingHorizontal: spacing.lg,
          opacity: inactive ? 0.5 : pressed ? 0.8 : 1,
        },
      ]}
    >
      {loading ? <ActivityIndicator color={foreground} /> : <Text style={[styles.label, { color: foreground }]}>{label}</Text>}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  button: {
    minHeight: 48,
    alignItems: 'center',
    justifyContent: 'center',
    borderWidth: 1,
  },
  label: {
    fontSize: 16,
    fontWeight: '600',
  },
});
