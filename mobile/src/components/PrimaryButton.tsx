import { Pressable, StyleSheet, Text } from 'react-native';

import { useTheme } from '@/theme';

/** Props for {@link PrimaryButton}. */
export interface PrimaryButtonProps {
  /** The text on the button; also what screen readers announce. */
  readonly label: string;
  /** Called when the button is pressed. */
  readonly onPress: () => void;
  /** Greys the button out and ignores presses. */
  readonly disabled?: boolean;
}

/**
 * The main call-to-action button.
 *
 * It is at least 48 points tall, the minimum comfortable touch target on both platforms.
 */
export function PrimaryButton({ label, onPress, disabled = false }: PrimaryButtonProps) {
  const { colors, spacing, radius } = useTheme();
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityState={{ disabled }}
      disabled={disabled}
      onPress={onPress}
      style={({ pressed }) => [
        styles.button,
        {
          backgroundColor: colors.primary,
          borderRadius: radius.md,
          paddingHorizontal: spacing.lg,
          opacity: disabled ? 0.5 : pressed ? 0.8 : 1,
        },
      ]}
    >
      <Text style={[styles.label, { color: colors.onPrimary }]}>{label}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  button: {
    minHeight: 48,
    alignItems: 'center',
    justifyContent: 'center',
  },
  label: {
    fontSize: 16,
    fontWeight: '600',
  },
});
