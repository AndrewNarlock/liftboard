import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import { useTheme } from '@/theme';

import { Icon, type IconName } from './Icon';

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
  /** `primary` (solid), `secondary` (quiet fill) or `danger` (destructive actions). */
  readonly variant?: 'primary' | 'secondary' | 'danger';
  /** `md` is 52 points tall, for the main action of a screen; `sm` is 44, for actions inside a card. */
  readonly size?: 'md' | 'sm';
  /** An icon before the label. */
  readonly icon?: IconName;
}

/**
 * The app's button. Even the small size is 44 points tall, the minimum comfortable touch target on
 * both platforms.
 */
export function PrimaryButton({
  label,
  onPress,
  disabled = false,
  loading = false,
  variant = 'primary',
  size = 'md',
  icon,
}: PrimaryButtonProps) {
  const { colors, radius } = useTheme();
  const inactive = disabled || loading;
  const background = variant === 'primary' ? colors.primary : colors.fill;
  const foreground = variant === 'primary' ? colors.onPrimary : variant === 'danger' ? colors.danger : colors.text;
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
          borderRadius: size === 'md' ? radius.md : 14,
          minHeight: size === 'md' ? 52 : 44,
          paddingHorizontal: size === 'md' ? 20 : 16,
          opacity: inactive ? 0.45 : pressed ? 0.8 : 1,
        },
      ]}
    >
      {loading ? (
        <ActivityIndicator color={foreground} />
      ) : (
        <View style={styles.content}>
          {icon ? <Icon name={icon} color={foreground} size={20} /> : null}
          <Text style={[styles.label, { color: foreground, fontSize: size === 'md' ? 16 : 15 }]}>{label}</Text>
        </View>
      )}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  button: { alignItems: 'center', justifyContent: 'center' },
  content: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  label: { fontWeight: '600' },
});
