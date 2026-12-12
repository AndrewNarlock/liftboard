import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import type { Workout } from '@/api/schema';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import type { WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { useMyProfile } from '../profile/useMyProfile';

import { dayTitle, localDay, setText, trainingMessage } from './trainingForm';
import { useDeleteWorkout, useWorkoutDay } from './useTraining';

/**
 * One calendar day: every workout saved on it, with each exercise and its sets, and buttons to
 * change or delete a workout.
 */
export function WorkoutDayScreen() {
  const { date } = useLocalSearchParams<{ date?: string }>();
  const day = date && /^\d{4}-\d{2}-\d{2}$/.test(date) ? date : localDay();
  const { colors } = useTheme();
  const profile = useMyProfile();
  const { data, error, isPending, refetch, isRefetching } = useWorkoutDay(day);
  const unit = profile.data?.unitPreference ?? 'KG';

  return (
    <Screen title={dayTitle(day)} edges={['bottom', 'left', 'right']} onRefresh={() => void refetch()} refreshing={isRefetching}>
      {isPending ? <ActivityIndicator accessibilityLabel="Loading the day" color={colors.text} /> : null}
      {error ? <FormMessage message={trainingMessage(error)} /> : null}
      {data && data.workouts.length === 0 ? (
        <Text style={[styles.empty, { color: colors.textMuted }]}>No workouts on this day.</Text>
      ) : null}
      {data?.workouts.map((workout) => <WorkoutCard key={workout.id} workout={workout} unit={unit} />)}
    </Screen>
  );
}

function WorkoutCard({ workout, unit }: { readonly workout: Workout; readonly unit: WeightUnit }) {
  const { colors, radius } = useTheme();
  const [confirming, setConfirming] = useState(false);
  const remove = useDeleteWorkout();
  return (
    <View style={[styles.card, { backgroundColor: colors.surface, borderColor: colors.border, borderRadius: radius.md }]}>
      <Text accessibilityRole="header" style={[styles.title, { color: colors.text }]}>
        {workout.name}
      </Text>
      {workout.exercises.map((exercise, i) => (
        <View key={i} style={[styles.exercise, { borderTopColor: colors.divider }]}>
          <Text style={[styles.exerciseName, { color: colors.text }]}>{exercise.name}</Text>
          {exercise.sets.map((set, j) => (
            <View key={j} style={styles.setRow}>
              <Text style={[styles.setNumber, { color: colors.textMuted }]}>Set {j + 1}</Text>
              <Text style={[styles.setValue, { color: set.reps === 0 ? colors.textMuted : colors.text }]}>{setText(set, unit)}</Text>
            </View>
          ))}
        </View>
      ))}
      <FormMessage message={remove.error ? trainingMessage(remove.error) : undefined} />
      {confirming ? (
        <View style={styles.actions}>
          <PrimaryButton label="Delete workout" variant="danger" size="sm" loading={remove.isPending} onPress={() => remove.mutate(workout.id)} />
          <PrimaryButton label="Keep it" variant="secondary" size="sm" onPress={() => setConfirming(false)} />
        </View>
      ) : (
        <View style={styles.actions}>
          <PrimaryButton
            label="Edit"
            icon="edit"
            variant="secondary"
            size="sm"
            onPress={() => router.push({ pathname: '/training/workout', params: { workoutId: workout.id } })}
          />
          <Pressable accessibilityRole="button" accessibilityLabel={`Delete ${workout.name}`} onPress={() => setConfirming(true)} hitSlop={8}>
            <Text style={[styles.deleteLink, { color: colors.danger }]}>Delete</Text>
          </Pressable>
        </View>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  empty: { fontSize: 15, textAlign: 'center' },
  card: { borderWidth: StyleSheet.hairlineWidth, padding: 14, gap: 10 },
  title: { fontSize: 18, fontWeight: '700' },
  exercise: { borderTopWidth: StyleSheet.hairlineWidth, paddingTop: 10, gap: 4 },
  exerciseName: { fontSize: 16, fontWeight: '600' },
  setRow: { flexDirection: 'row', justifyContent: 'space-between' },
  setNumber: { fontSize: 14 },
  setValue: { fontSize: 15, fontWeight: '600' },
  actions: { flexDirection: 'row', alignItems: 'center', gap: 16 },
  deleteLink: { fontSize: 15, fontWeight: '600' },
});
