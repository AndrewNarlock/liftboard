import { Pressable, StyleSheet, Text, View } from 'react-native';

import { useTheme, type PlateKey } from '@/theme';

const LETTERS: Readonly<Record<PlateKey, string>> = { SQUAT: 'S', BENCH: 'B', DEADLIFT: 'D', TOTAL: 'T' };
const SHORT_NAMES: Readonly<Record<PlateKey, string>> = { SQUAT: 'Squat', BENCH: 'Bench', DEADLIFT: 'Deadlift', TOTAL: 'Total' };

/** Props for {@link LiftDisc}. */
export interface LiftDiscProps {
  readonly lift: PlateKey;
  /** Diameter in points. */
  readonly size?: number;
}

/**
 * A lift drawn as a weight plate in its competition color, with its first letter. The total is not
 * one plate, so it is drawn as an outline. Decoration: the text or button next to it names the lift
 * for screen readers.
 */
export function LiftDisc({ lift, size = 48 }: LiftDiscProps) {
  const { colors, plates } = useTheme();
  const plate = plates[lift];
  const outlined = lift === 'TOTAL';
  return (
    <View
      accessibilityElementsHidden
      importantForAccessibility="no-hide-descendants"
      style={[
        styles.disc,
        {
          width: size,
          height: size,
          borderRadius: size / 2,
          backgroundColor: outlined ? colors.background : plate.color,
          borderColor: outlined ? plate.line : 'rgba(0, 0, 0, 0.14)',
          borderWidth: outlined ? 2 : Math.max(2, Math.round(size * 0.12)),
        },
      ]}
    >
      <Text style={{ color: outlined ? colors.text : plate.on, fontSize: Math.round(size * 0.34), fontWeight: '800' }}>
        {LETTERS[lift]}
      </Text>
    </View>
  );
}

/** Props for {@link LiftPicker}. */
export interface LiftPickerProps<T extends PlateKey> {
  /** The group's name for screen readers, such as "Lift" or "Board". */
  readonly label: string;
  /** The lifts to offer, with the names screen readers announce. */
  readonly choices: readonly { readonly value: T; readonly label: string }[];
  /** The selected lift, or `null` before one is picked. */
  readonly value: T | null;
  readonly onChange: (value: T) => void;
  /** A problem to show under the discs. */
  readonly error?: string;
}

/** A row of plate discs that works as a set of radio buttons. The selected disc gets a ring. */
export function LiftPicker<T extends PlateKey>({ label, choices, value, onChange, error }: LiftPickerProps<T>) {
  const { colors } = useTheme();
  return (
    <View style={styles.picker}>
      <View accessibilityRole="radiogroup" accessibilityLabel={label} style={styles.row}>
        {choices.map((choice) => {
          const selected = choice.value === value;
          return (
            <Pressable
              key={choice.value}
              accessibilityRole="radio"
              accessibilityLabel={choice.label}
              accessibilityState={{ checked: selected }}
              onPress={() => onChange(choice.value)}
              style={({ pressed }) => [styles.option, { opacity: pressed ? 0.75 : 1 }]}
            >
              <View style={[styles.ring, { borderColor: selected ? colors.text : 'transparent' }]}>
                <LiftDisc lift={choice.value} />
              </View>
              <Text
                numberOfLines={1}
                style={{ fontSize: 13, fontWeight: selected ? '600' : '500', color: selected ? colors.text : colors.textMuted }}
              >
                {SHORT_NAMES[choice.value]}
              </Text>
            </Pressable>
          );
        })}
      </View>
      {error ? <Text style={[styles.error, { color: colors.danger }]}>{error}</Text> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  disc: { alignItems: 'center', justifyContent: 'center' },
  picker: { gap: 6 },
  row: { flexDirection: 'row' },
  option: { flex: 1, alignItems: 'center', gap: 4, minHeight: 44 },
  ring: { padding: 2, borderWidth: 2.5, borderRadius: 999 },
  error: { fontSize: 13, textAlign: 'center' },
});
