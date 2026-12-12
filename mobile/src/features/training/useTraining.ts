import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';

import type { ApiFailure } from '@/api/errors';
import type {
  Exercise,
  ExerciseList,
  Routine,
  RoutineList,
  SaveRoutineRequest,
  SaveWorkoutRequest,
  UpdateWorkoutRequest,
  Workout,
  WorkoutCalendar,
  WorkoutDay,
  WorkoutDraft,
} from '@/api/schema';

import {
  createExercise,
  createRoutine,
  deleteExercise,
  deleteRoutine,
  deleteWorkout,
  getCalendar,
  getExercises,
  getRoutine,
  getRoutines,
  getWorkout,
  getWorkoutDay,
  getWorkoutDraft,
  saveWorkout,
  updateRoutine,
  updateWorkout,
} from './trainingApi';

/** Query keys for the workout tracker. Everything sits under `training`, so one call refreshes it all. */
export const trainingKeys = {
  all: ['training'] as const,
  exercises: ['training', 'exercises'] as const,
  routines: ['training', 'routines'] as const,
  routine: (id: string) => ['training', 'routine', id] as const,
  draft: (routineId: string) => ['training', 'draft', routineId] as const,
  workout: (id: string) => ['training', 'workout', id] as const,
  day: (date: string) => ['training', 'day', date] as const,
  month: (month: string) => ['training', 'month', month] as const,
};

/** The exercises you can pick. */
export function useExercises() {
  return useQuery<ExerciseList, ApiFailure>({ queryKey: trainingKeys.exercises, queryFn: () => getExercises() });
}

/** Your routines and the routine limit. */
export function useRoutines() {
  return useQuery<RoutineList, ApiFailure>({ queryKey: trainingKeys.routines, queryFn: () => getRoutines() });
}

/**
 * One of your routines.
 *
 * @param id the routine; nothing is loaded while it is undefined
 */
export function useRoutine(id: string | undefined) {
  return useQuery<Routine, ApiFailure>({
    queryKey: trainingKeys.routine(id ?? ''),
    queryFn: () => getRoutine(id as string),
    enabled: !!id,
  });
}

/**
 * A workout to fill in from a routine. Always read fresh, so it starts from the latest numbers.
 *
 * @param routineId the routine; nothing is loaded while it is undefined
 */
export function useWorkoutDraft(routineId: string | undefined) {
  return useQuery<WorkoutDraft, ApiFailure>({
    queryKey: trainingKeys.draft(routineId ?? ''),
    queryFn: () => getWorkoutDraft(routineId as string),
    enabled: !!routineId,
    gcTime: 0,
  });
}

/**
 * One of your workouts.
 *
 * @param id the workout; nothing is loaded while it is undefined
 */
export function useWorkout(id: string | undefined) {
  return useQuery<Workout, ApiFailure>({
    queryKey: trainingKeys.workout(id ?? ''),
    queryFn: () => getWorkout(id as string),
    enabled: !!id,
  });
}

/**
 * Your workouts on one day.
 *
 * @param date `YYYY-MM-DD`
 */
export function useWorkoutDay(date: string) {
  return useQuery<WorkoutDay, ApiFailure>({ queryKey: trainingKeys.day(date), queryFn: () => getWorkoutDay(date) });
}

/**
 * Your workouts in one month.
 *
 * @param month `YYYY-MM`
 */
export function useCalendar(month: string) {
  return useQuery<WorkoutCalendar, ApiFailure>({ queryKey: trainingKeys.month(month), queryFn: () => getCalendar(month) });
}

/** Refreshes everything in the tracker after a change, since lists, the calendar and drafts all depend on each other. */
function useRefreshTraining() {
  const queryClient = useQueryClient();
  return () => queryClient.invalidateQueries({ queryKey: trainingKeys.all });
}

/** Adds an exercise to your list. */
export function useCreateExercise() {
  const refresh = useRefreshTraining();
  return useMutation<Exercise, ApiFailure, string>({ mutationFn: (name) => createExercise(name), onSuccess: refresh });
}

/** Deletes one of your exercises. */
export function useDeleteExercise() {
  const refresh = useRefreshTraining();
  return useMutation<void, ApiFailure, string>({ mutationFn: (id) => deleteExercise(id), onSuccess: refresh });
}

/** Makes a routine, or changes one when an id is given. */
export function useSaveRoutine() {
  const refresh = useRefreshTraining();
  return useMutation<Routine, ApiFailure, { readonly id?: string; readonly body: SaveRoutineRequest }>({
    mutationFn: ({ id, body }) => (id ? updateRoutine(id, body) : createRoutine(body)),
    onSuccess: refresh,
  });
}

/** Deletes a routine. */
export function useDeleteRoutine() {
  const refresh = useRefreshTraining();
  return useMutation<void, ApiFailure, string>({ mutationFn: (id) => deleteRoutine(id), onSuccess: refresh });
}

/** Saves a finished workout to the calendar. */
export function useSaveWorkout() {
  const refresh = useRefreshTraining();
  return useMutation<Workout, ApiFailure, SaveWorkoutRequest>({ mutationFn: (body) => saveWorkout(body), onSuccess: refresh });
}

/** Changes the day and sets of a saved workout. */
export function useUpdateWorkout() {
  const refresh = useRefreshTraining();
  return useMutation<Workout, ApiFailure, { readonly id: string; readonly body: UpdateWorkoutRequest }>({
    mutationFn: ({ id, body }) => updateWorkout(id, body),
    onSuccess: refresh,
  });
}

/** Deletes a workout. */
export function useDeleteWorkout() {
  const refresh = useRefreshTraining();
  return useMutation<void, ApiFailure, string>({ mutationFn: (id) => deleteWorkout(id), onSuccess: refresh });
}
