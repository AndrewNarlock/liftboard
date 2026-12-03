import { Pressable, StyleSheet, Text, View } from 'react-native';

import { useTheme } from '@/theme';

import { Icon, type IconName } from './Icon';

/** Props for {@link IconButton}. */
export interface IconButtonProps {
  readonly icon: IconName;
  /** What the button does, for screen readers, for example "Settings". */
  readonly label: string;
  readonly onPress: () => void;
  /**
   * `plain` has no background (top bars), `filled` sits on a quiet fill, `floating` is a raised
   * circle with a shadow (over the map).
   */
  readonly variant?: 'plain' | 'filled' | 'floating';
  /** A count shown in a small badge, such as unread notifications. Nothing shows for 0. */
  readonly badge?: number;
  readonly disabled?: boolean;
  /** Diameter in points; never less than 44, the minimum touch target. */
  readonly size?: number;
  /** For a button that shows or hides something: whether it is showing. */
  readonly expanded?: boolean;
}

/** A round button with one icon and a spoken label. */
export function IconButton({
  icon,
  label,
  onPress,
  variant = 'plain',
  badge = 0,
  disabled = false,
  size = 44,
  expanded,
}: IconButtonProps) {
  const { colors } = useTheme();
  const diameter = Math.max(44, size);
  const background = variant === 'plain' ? 'transparent' : variant === 'filled' ? colors.fill : colors.surface;
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={badge > 0 ? `${label}, ${badge} new` : label}
      accessibilityState={{ disabled, expanded }}
      disabled={disabled}
      onPress={onPress}
      hitSlop={4}
      style={({ pressed }) => [
        styles.button,
        { width: diameter, height: diameter, borderRadius: diameter / 2, backgroundColor: background, opacity: disabled ? 0.4 : pressed ? 0.7 : 1 },
        variant === 'floating' ? [styles.floating, { shadowColor: colors.shadow }] : null,
      ]}
    >
      <Icon name={icon} color={colors.text} size={22} />
      {badge > 0 ? (
        <View style={[styles.badge, { backgroundColor: colors.primary, borderColor: variant === 'floating' ? colors.surface : colors.background }]}>
          <Text style={[styles.badgeText, { color: colors.onPrimary }]}>{badge > 99 ? '99+' : badge}</Text>
        </View>
      ) : null}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  button: { alignItems: 'center', justifyContent: 'center' },
  floating: { shadowOpacity: 1, shadowRadius: 12, shadowOffset: { width: 0, height: 2 }, elevation: 4 },
  badge: {
    position: 'absolute',
    top: 4,
    right: 2,
    minWidth: 18,
    height: 18,
    paddingHorizontal: 4,
    borderRadius: 9,
    borderWidth: 2,
    alignItems: 'center',
    justifyContent: 'center',
  },
  badgeText: { fontSize: 10, fontWeight: '700' },
});
