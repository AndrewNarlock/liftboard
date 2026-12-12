import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';

import type { ExerciseSets } from '@/api/schema';
import { FormMessage } from '@/components/FormMessage';
import { IconButton } from '@/components/IconButton';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import type { WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { useMyProfile } from '../profile/useMyProfile';

import { ExerciseCard } from './ExerciseCard';
import { addDays, dayTitle, localDay, readSets, toDrafts, trainingMessage, type ExerciseDraft } from './trainingForm';
import { useSaveWorkout, useUpdateWorkout, useWorkout, useWorkoutDraft } from './useTraining';

/** What the workout form starts from: a routine's draft for a new workout, or a saved workout to change. */
interface Start {
  readonly name: string;
  readonly exercises: readonly ExerciseSets[];
  readonly day: string;
  readonly routineId?: string;
  readonly workoutId?: string;
}

/**
 * Fills in a workout. With `routineId` it starts from the routine, using last time's numbers, and
 * "Finish and save" puts it on today's calendar day (the day can be moved back). With `workoutId`
 * it changes a saved workout.
 */
export function WorkoutScreen({ today = localDay() }: { readonly today?: string }) {
  const { routineId, workoutId } = useLocalSearchParams<{ routineId?: string; workoutId?: string }>();
  const { colors } = useTheme();
  const profile = useMyProfile();
  const draft = useWorkoutDraft(workoutId ? undefined : routineId);
  const saved = useWorkout(workoutId);
  const source = workoutId ? saved : draft;

  if (profile.isPending || source.isPending) {
    return (
      <Screen edges={['bottom', 'left', 'right']}>
        <ActivityIndicator accessibilityLabel="Loading the workout" color={colors.text} />
      </Screen>
    );
  }
  if (source.error || !source.data) {
    return (
      <Screen title="Workout" edges={['bottom', 'left', 'right']}>
        <FormMessage message={trainingMessage(source.error)} />
      </Screen>
    );
  }
  const unit = profile.data?.unitPreference ?? 'KG';
  const start: Start = saved.data
    ? { name: saved.data.name, exercises: saved.data.exercises, day: saved.data.performedOn, workoutId: saved.data.id }
    : { name: draft.data?.name ?? '', exercises: draft.data?.exercises ?? [], day: today, routineId: draft.data?.routineId };
  return <WorkoutForm key={start.workoutId ?? start.routineId} start={start} unit={unit} today={today} />;
}

function WorkoutForm({ start, unit, today }: { readonly start: Start; readonly unit: WeightUnit; readonly today: string }) {
  const { colors } = useTheme();
  const [exercises, setExercises] = useState<ExerciseDraft[]>(() => toDrafts(start.exercises, unit));
  const [day, setDay] = useState(start.day);
  const [problem, setProblem] = useState<string | undefined>();
  const create = useSaveWorkout();
  const update = useUpdateWorkout();
  const save = start.workoutId ? update : create;
  const editing = !!start.workoutId;

  const submit = () => {
    const result = readSets(exercises, unit, 0);
    if (!result.ok) {
      setProblem(result.message);
      return;
    }
    setProblem(undefined);
    const done = () => {
      router.back();
      if (!editing) {
        router.navigate('/calendar');
      }
    };
    if (start.workoutId) {
      update.mutate(
        { id: start.workoutId, body: { performedOn: day, exercises: result.sets.map((sets) => ({ sets })) } },
        { onSuccess: done },
      );
    } else {
      create.mutate(
        {
          routineId: start.routineId as string,
          performedOn: day,
          exercises: exercises.map((exercise, i) => ({ exerciseId: exercise.exerciseId as string, sets: result.sets[i] ?? [] })),
        },
        { onSuccess: done },
      );
    }
  };

  return (
    <Screen title={start.name} subtitle={editing ? 'Change what you lifted' : 'Fill in what you lifted. 0 reps means skipped.'} edges={['bottom', 'left', 'right']}>
      <View style={[styles.dayRow, { backgroundColor: colors.fill }]}>
        <IconButton icon="chevron-left" label="Day before" onPress={() => setDay(addDays(day, -1))} />
        <Text style={[styles.day, { color: colors.text }]} accessibilityLabel={`Workout day: ${dayTitle(day)}`}>
          {day === today ? `Today, ${dayTitle(day).split(', ')[1]}` : dayTitle(day)}
        </Text>
        <IconButton icon="chevron-right" label="Day after" disabled={day >= today} onPress={() => setDay(addDays(day, 1))} />
      </View>
      {exercises.map((exercise, index) => (
        <ExerciseCard
          key={`${exercise.exerciseId ?? exercise.name}-${index}`}
          exercise={exercise}
          unit={unit}
          onChangeSets={(sets) => setExercises(exercises.map((e, i) => (i === index ? { ...e, sets } : e)))}
        />
      ))}
      <FormMessage message={problem ?? (save.error ? trainingMessage(save.error) : undefined)} />
      <PrimaryButton label={editing ? 'Save changes' : 'Finish and save'} icon="check" onPress={submit} loading={save.isPending} />
    </Screen>
  );
}

const styles = StyleSheet.create({
  dayRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', borderRadius: 16, paddingHorizontal: 4 },
  day: { fontSize: 16, fontWeight: '700' },
});
