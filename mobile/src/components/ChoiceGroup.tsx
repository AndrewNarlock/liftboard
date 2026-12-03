import { Pressable, StyleSheet, Text, View } from 'react-native';

import { useTheme } from '@/theme';

import { Icon, type IconName } from './Icon';

/** One option of a {@link ChoiceGroup}. */
export interface Choice<T extends string> {
  readonly value: T;
  readonly label: string;
  /** An icon before the label, such as a sun for the light theme. */
  readonly icon?: IconName;
}

/** Props for {@link ChoiceGroup}. */
export interface ChoiceGroupProps<T extends string> {
  /** The group's label. Screen readers always hear it; `hideLabel` only hides it from view. */
  readonly label: string;
  /** The options. */
  readonly choices: readonly Choice<T>[];
  /** The selected value, or `null` for none. */
  readonly value: T | null;
  /** Called with the chosen value. */
  readonly onChange: (value: T) => void;
  /** A problem to show under the group. */
  readonly error?: string;
  /** Hides the label from view when the screen already makes the group's purpose clear. */
  readonly hideLabel?: boolean;
}

/** Up to this many options share one track as a segmented control; more wrap as chips. */
const SEGMENTED_MAX = 3;
/** Longer labels than this, added up, would be cut off in a segmented track, so they wrap as chips. */
const SEGMENTED_MAX_CHARACTERS = 30;

/**
 * Mutually exclusive options. Two or three short options look like a segmented control; longer
 * lists wrap as chips. Either way they work with screen readers as radio buttons.
 */
export function ChoiceGroup<T extends string>({ label, choices, value, onChange, error, hideLabel = false }: ChoiceGroupProps<T>) {
  const { colors, spacing } = useTheme();
  const segmented =
    choices.length <= SEGMENTED_MAX && choices.reduce((total, choice) => total + choice.label.length, 0) <= SEGMENTED_MAX_CHARACTERS;
  return (
    <View style={{ gap: spacing.sm }} accessibilityRole="radiogroup" accessibilityLabel={label}>
      {hideLabel ? null : <Text style={[styles.label, { color: colors.textMuted }]}>{label}</Text>}
      <View style={segmented ? [styles.track, { backgroundColor: colors.fill }] : [styles.wrap, { gap: spacing.sm }]}>
        {choices.map((choice) => {
          const selected = choice.value === value;
          const look = segmented
            ? [styles.segment, selected ? [styles.raised, { backgroundColor: colors.fillStrong, shadowColor: colors.shadow }] : null]
            : [styles.chip, { backgroundColor: selected ? colors.primary : colors.fill }];
          const text = segmented ? colors.text : selected ? colors.onPrimary : colors.text;
          return (
            <Pressable
              key={choice.value}
              accessibilityRole="radio"
              accessibilityLabel={choice.label}
              accessibilityState={{ checked: selected }}
              onPress={() => onChange(choice.value)}
              hitSlop={segmented ? { top: 4, bottom: 4 } : undefined}
              style={({ pressed }) => [look, { opacity: pressed ? 0.75 : 1 }]}
            >
              {choice.icon ? <Icon name={choice.icon} color={text} size={18} /> : null}
              <Text numberOfLines={1} style={{ color: text, fontSize: 15, fontWeight: selected ? '600' : '500' }}>
                {choice.label}
              </Text>
            </Pressable>
          );
        })}
      </View>
      {error ? <Text style={{ color: colors.danger, fontSize: 13 }}>{error}</Text> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  label: { fontSize: 13, fontWeight: '600' },
  track: { flexDirection: 'row', borderRadius: 14, padding: 4, gap: 4 },
  segment: {
    flex: 1,
    flexDirection: 'row',
    gap: 6,
    minHeight: 40,
    borderRadius: 11,
    alignItems: 'center',
    justifyContent: 'center',
    paddingHorizontal: 8,
  },
  raised: { shadowOpacity: 1, shadowRadius: 3, shadowOffset: { width: 0, height: 1 }, elevation: 1 },
  wrap: { flexDirection: 'row', flexWrap: 'wrap' },
  chip: { flexDirection: 'row', alignItems: 'center', gap: 6, minHeight: 44, paddingHorizontal: 16, borderRadius: 22, justifyContent: 'center' },
});
