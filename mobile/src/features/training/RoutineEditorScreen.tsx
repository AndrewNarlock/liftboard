import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import type { Routine } from '@/api/schema';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import type { WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { useMyProfile } from '../profile/useMyProfile';

import { ExerciseCard } from './ExerciseCard';
import { ExercisePicker } from './ExercisePicker';
import { MAX_EXERCISES, MAX_NAME_LENGTH, readSets, toDrafts, trainingMessage, type ExerciseDraft } from './trainingForm';
import { useDeleteRoutine, useRoutine, useSaveRoutine } from './useTraining';

/**
 * Makes a new routine, or changes one when the route has an `id`: a name, then exercises with a row
 * per set (weight and reps). "Add exercise" opens the exercise list. An existing routine can be
 * deleted at the bottom.
 */
export function RoutineEditorScreen() {
  const { id } = useLocalSearchParams<{ id?: string }>();
  const { colors } = useTheme();
  const profile = useMyProfile();
  const routine = useRoutine(id);

  if (profile.isPending || (id && routine.isPending)) {
    return (
      <Screen edges={['bottom', 'left', 'right']}>
        <ActivityIndicator accessibilityLabel="Loading the routine" color={colors.text} />
      </Screen>
    );
  }
  if (routine.error) {
    return (
      <Screen title="Routine" edges={['bottom', 'left', 'right']}>
        <FormMessage message={trainingMessage(routine.error)} />
      </Screen>
    );
  }
  const unit = profile.data?.unitPreference ?? 'KG';
  return <RoutineForm key={routine.data?.id ?? 'new'} routine={id ? routine.data : undefined} unit={unit} />;
}

function RoutineForm({ routine, unit }: { readonly routine?: Routine; readonly unit: WeightUnit }) {
  const { colors } = useTheme();
  const [name, setName] = useState(routine?.name ?? '');
  const [exercises, setExercises] = useState<ExerciseDraft[]>(routine ? toDrafts(routine.exercises, unit) : []);
  const [picking, setPicking] = useState(false);
  const [problem, setProblem] = useState<string | undefined>();
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const save = useSaveRoutine();
  const remove = useDeleteRoutine();

  const submit = () => {
    const trimmed = name.trim();
    if (!trimmed) {
      setProblem('Give the routine a name.');
      return;
    }
    const result = readSets(exercises, unit, 1);
    if (!result.ok) {
      setProblem(result.message);
      return;
    }
    setProblem(undefined);
    const body = {
      name: trimmed,
      exercises: exercises.map((exercise, i) => ({ exerciseId: exercise.exerciseId as string, sets: result.sets[i] ?? [] })),
    };
    save.mutate({ id: routine?.id, body }, { onSuccess: () => router.back() });
  };

  const message = problem ?? (save.error ? trainingMessage(save.error) : remove.error ? trainingMessage(remove.error) : undefined);

  return (
    <Screen title={routine ? 'Edit routine' : 'New routine'} edges={['bottom', 'left', 'right']}>
      <TextField label="Name" value={name} onChangeText={setName} placeholder="Push Day" maxLength={MAX_NAME_LENGTH} />
      {exercises.map((exercise, index) => (
        <ExerciseCard
          key={`${exercise.exerciseId}-${index}`}
          exercise={exercise}
          unit={unit}
          onChangeSets={(sets) => setExercises(exercises.map((e, i) => (i === index ? { ...e, sets } : e)))}
          onRemove={() => setExercises(exercises.filter((_, i) => i !== index))}
        />
      ))}
      {exercises.length < MAX_EXERCISES ? (
        <PrimaryButton label="Add exercise" icon="plus" variant="secondary" onPress={() => setPicking(true)} />
      ) : null}
      <FormMessage message={message} />
      <PrimaryButton label={routine ? 'Save changes' : 'Save routine'} onPress={submit} loading={save.isPending} />
      {routine ? (
        <View style={styles.delete}>
          {confirmingDelete ? (
            <>
              <Text style={[styles.deleteText, { color: colors.textMuted }]}>
                Delete this routine? Workouts you saved from it stay on your calendar.
              </Text>
              <PrimaryButton
                label="Delete routine"
                variant="danger"
                size="sm"
                loading={remove.isPending}
                onPress={() => remove.mutate(routine.id, { onSuccess: () => router.back() })}
              />
              <PrimaryButton label="Keep it" variant="secondary" size="sm" onPress={() => setConfirmingDelete(false)} />
            </>
          ) : (
            <Pressable accessibilityRole="button" accessibilityLabel="Delete this routine" onPress={() => setConfirmingDelete(true)} hitSlop={8}>
              <Text style={[styles.deleteLink, { color: colors.danger }]}>Delete routine</Text>
            </Pressable>
          )}
        </View>
      ) : null}
      <ExercisePicker
        visible={picking}
        onClose={() => setPicking(false)}
        onPick={(exercise) => {
          setPicking(false);
          setExercises([...exercises, { exerciseId: exercise.id, name: exercise.name, sets: [{ weight: '', reps: '8' }] }]);
        }}
      />
    </Screen>
  );
}

const styles = StyleSheet.create({
  delete: { gap: 10, alignItems: 'stretch' },
  deleteText: { fontSize: 14, lineHeight: 19, textAlign: 'center' },
  deleteLink: { fontSize: 15, fontWeight: '600', textAlign: 'center', paddingVertical: 8 },
});
