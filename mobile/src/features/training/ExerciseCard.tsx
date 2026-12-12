import { Pressable, StyleSheet, Text, TextInput, View } from 'react-native';

import { Icon } from '@/components/Icon';
import { unitLabel, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { MAX_SETS, nextSet, type ExerciseDraft, type SetDraft } from './trainingForm';

/** Props for {@link ExerciseCard}. */
export interface ExerciseCardProps {
  /** The exercise and its set rows. */
  readonly exercise: ExerciseDraft;
  /** The unit weights are typed in. */
  readonly unit: WeightUnit;
  /** Called with the new rows after any change. */
  readonly onChangeSets: (sets: SetDraft[]) => void;
  /** Takes the exercise out; no remove button when missing. */
  readonly onRemove?: () => void;
}

/**
 * One exercise with a row per set: the set number, the weight, the reps and a button to take the set
 * out, then "Add set", which copies the last row.
 */
export function ExerciseCard({ exercise, unit, onChangeSets, onRemove }: ExerciseCardProps) {
  const { colors, radius } = useTheme();
  const sets = exercise.sets;
  const change = (index: number, patch: Partial<SetDraft>) =>
    onChangeSets(sets.map((set, i) => (i === index ? { ...set, ...patch } : set)));
  const inputStyle = [styles.input, { backgroundColor: colors.fill, color: colors.text, borderRadius: radius.sm }];

  return (
    <View style={[styles.card, { backgroundColor: colors.surface, borderColor: colors.border, borderRadius: radius.md }]}>
      <View style={styles.header}>
        <Text style={[styles.name, { color: colors.text }]} numberOfLines={1}>
          {exercise.name}
        </Text>
        {onRemove ? (
          <Pressable accessibilityRole="button" accessibilityLabel={`Remove ${exercise.name}`} onPress={onRemove} hitSlop={10}>
            <Icon name="close" color={colors.textMuted} size={20} />
          </Pressable>
        ) : null}
      </View>
      <View style={styles.row}>
        <Text style={[styles.colSet, styles.colHead, { color: colors.textMuted }]}>Set</Text>
        <Text style={[styles.colValue, styles.colHead, { color: colors.textMuted }]}>{unitLabel(unit)}</Text>
        <Text style={[styles.times, { color: 'transparent' }]}>×</Text>
        <Text style={[styles.colValue, styles.colHead, { color: colors.textMuted }]}>Reps</Text>
        <View style={styles.colRemove} />
      </View>
      {sets.map((set, index) => (
        <View key={index} style={styles.row}>
          <Text style={[styles.colSet, styles.setNumber, { color: colors.text }]}>{index + 1}</Text>
          <TextInput
            accessibilityLabel={`${exercise.name}, set ${index + 1}, weight in ${unitLabel(unit)}`}
            value={set.weight}
            onChangeText={(weight) => change(index, { weight })}
            keyboardType="decimal-pad"
            placeholder="0"
            placeholderTextColor={colors.textMuted}
            maxLength={7}
            selectTextOnFocus
            style={[inputStyle, styles.colValue]}
          />
          <Text style={[styles.times, { color: colors.textMuted }]}>×</Text>
          <TextInput
            accessibilityLabel={`${exercise.name}, set ${index + 1}, reps`}
            value={set.reps}
            onChangeText={(reps) => change(index, { reps })}
            keyboardType="number-pad"
            placeholder="0"
            placeholderTextColor={colors.textMuted}
            maxLength={3}
            selectTextOnFocus
            style={[inputStyle, styles.colValue]}
          />
          <View style={styles.colRemove}>
            {sets.length > 1 ? (
              <Pressable
                accessibilityRole="button"
                accessibilityLabel={`Remove set ${index + 1} of ${exercise.name}`}
                onPress={() => onChangeSets(sets.filter((_, i) => i !== index))}
                hitSlop={8}
              >
                <Icon name="minus" color={colors.textMuted} size={20} />
              </Pressable>
            ) : null}
          </View>
        </View>
      ))}
      {sets.length < MAX_SETS ? (
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={`Add a set to ${exercise.name}`}
          onPress={() => onChangeSets([...sets, nextSet(sets)])}
          style={styles.addSet}
          hitSlop={6}
        >
          <Icon name="plus" color={colors.text} size={18} />
          <Text style={[styles.addSetText, { color: colors.text }]}>Add set</Text>
        </Pressable>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  card: { borderWidth: StyleSheet.hairlineWidth, padding: 14, gap: 8 },
  header: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  name: { flex: 1, fontSize: 17, fontWeight: '700' },
  row: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  colHead: { fontSize: 12, fontWeight: '600', textTransform: 'uppercase' },
  colSet: { width: 34, textAlign: 'center' },
  setNumber: { fontSize: 15, fontWeight: '600' },
  colValue: { flex: 1, textAlign: 'center' },
  times: { fontSize: 15, width: 12, textAlign: 'center' },
  colRemove: { width: 28, alignItems: 'center' },
  input: { minHeight: 44, fontSize: 17, fontWeight: '600', paddingHorizontal: 8 },
  addSet: { flexDirection: 'row', alignItems: 'center', gap: 6, alignSelf: 'flex-start', paddingVertical: 6 },
  addSetText: { fontSize: 15, fontWeight: '600' },
});
