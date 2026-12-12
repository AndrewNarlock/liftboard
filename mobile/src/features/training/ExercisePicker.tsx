import { useMemo, useState } from 'react';
import { ActivityIndicator, Modal, Pressable, ScrollView, StyleSheet, Text, TextInput, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';

import type { Exercise } from '@/api/schema';
import { FormMessage } from '@/components/FormMessage';
import { Icon } from '@/components/Icon';
import { SheetBar } from '@/components/SheetBar';
import { useTheme } from '@/theme';

import { MAX_NAME_LENGTH, trainingMessage } from './trainingForm';
import { useCreateExercise, useDeleteExercise, useExercises } from './useTraining';

/** Props for {@link ExercisePicker}. */
export interface ExercisePickerProps {
  /** Whether the picker is open. */
  readonly visible: boolean;
  /** Called with the exercise the user picked or just made. */
  readonly onPick: (exercise: Exercise) => void;
  /** Closes the picker without picking. */
  readonly onClose: () => void;
}

/**
 * A full-screen list of exercises to add to a routine: a search box, the built-in exercises and the
 * user's own, and "Add <name>" when the typed name is not in the list yet, which saves it for every
 * routine. The user's own exercises can be deleted here.
 */
export function ExercisePicker({ visible, onPick, onClose }: ExercisePickerProps) {
  const { colors, radius } = useTheme();
  const [query, setQuery] = useState('');
  const exercises = useExercises();
  const create = useCreateExercise();
  const remove = useDeleteExercise();

  const typed = query.trim();
  const matches = useMemo(() => {
    const all = exercises.data?.exercises ?? [];
    const needle = typed.toLowerCase();
    return needle ? all.filter((e) => e.name.toLowerCase().includes(needle)) : all;
  }, [exercises.data, typed]);
  const exact = matches.some((e) => e.name.toLowerCase() === typed.toLowerCase());

  const pick = (exercise: Exercise) => {
    setQuery('');
    create.reset();
    remove.reset();
    onPick(exercise);
  };
  const close = () => {
    setQuery('');
    create.reset();
    remove.reset();
    onClose();
  };
  const error = create.error ?? remove.error;

  return (
    <Modal visible={visible} animationType="slide" presentationStyle="pageSheet" onRequestClose={close}>
      <SafeAreaView style={[styles.fill, { backgroundColor: colors.background }]}>
        <SheetBar title="Add exercise" left={{ label: 'Cancel', onPress: close }} />
        <View style={styles.searchWrap}>
          <TextInput
            accessibilityLabel="Search or name a new exercise"
            value={query}
            onChangeText={setQuery}
            placeholder="Search or type a new exercise"
            placeholderTextColor={colors.textMuted}
            maxLength={MAX_NAME_LENGTH}
            autoCorrect={false}
            style={[styles.search, { backgroundColor: colors.fill, color: colors.text, borderRadius: radius.sm }]}
          />
        </View>
        <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={styles.list}>
          <FormMessage message={error ? trainingMessage(error) : undefined} />
          {typed && !exact && exercises.data ? (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel={`Add ${typed} as a new exercise`}
              disabled={create.isPending}
              onPress={() => create.mutate(typed, { onSuccess: pick })}
              style={[styles.row, { borderBottomColor: colors.divider }]}
            >
              <Icon name="plus" color={colors.text} size={20} />
              <Text style={[styles.rowText, styles.strong, { color: colors.text }]}>
                {create.isPending ? 'Adding…' : `Add “${typed}”`}
              </Text>
            </Pressable>
          ) : null}
          {exercises.isPending ? <ActivityIndicator accessibilityLabel="Loading exercises" color={colors.text} /> : null}
          {exercises.error ? <FormMessage message={trainingMessage(exercises.error)} /> : null}
          {matches.map((exercise) => (
            <View key={exercise.id} style={[styles.row, { borderBottomColor: colors.divider }]}>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel={`Add ${exercise.name}`}
                onPress={() => pick(exercise)}
                style={styles.rowMain}
              >
                <Text style={[styles.rowText, { color: colors.text }]}>{exercise.name}</Text>
                {!exercise.builtIn ? <Text style={[styles.mine, { color: colors.textMuted }]}>Yours</Text> : null}
              </Pressable>
              {!exercise.builtIn ? (
                <Pressable
                  accessibilityRole="button"
                  accessibilityLabel={`Delete ${exercise.name} from your exercises`}
                  onPress={() => remove.mutate(exercise.id)}
                  hitSlop={8}
                >
                  <Text style={[styles.mine, { color: colors.danger }]}>Delete</Text>
                </Pressable>
              ) : null}
            </View>
          ))}
          {exercises.data && matches.length === 0 && !typed ? (
            <Text style={[styles.mine, { color: colors.textMuted }]}>No exercises yet.</Text>
          ) : null}
        </ScrollView>
      </SafeAreaView>
    </Modal>
  );
}

const styles = StyleSheet.create({
  fill: { flex: 1 },
  searchWrap: { paddingHorizontal: 16, paddingBottom: 8 },
  search: { minHeight: 48, fontSize: 17, paddingHorizontal: 14 },
  list: { paddingHorizontal: 16, paddingBottom: 32 },
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
    minHeight: 52,
    borderBottomWidth: StyleSheet.hairlineWidth,
  },
  rowMain: { flex: 1, flexDirection: 'row', alignItems: 'center', gap: 8, minHeight: 52 },
  rowText: { fontSize: 17 },
  strong: { fontWeight: '700' },
  mine: { fontSize: 14, fontWeight: '600' },
});
