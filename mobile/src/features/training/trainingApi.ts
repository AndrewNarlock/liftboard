import { callApiAs, callApiNoContent } from '@/api/call';
import { api, type ApiClient } from '@/api/client';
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

/**
 * Calls to the private workout tracker (docs/PLAN.md section 19). Weights are in kilograms. Every
 * function throws `ApiFailure` on failure.
 */

/** The built-in exercises and your own. */
export function getExercises(client: ApiClient = api): Promise<ExerciseList> {
  return callApiAs<ExerciseList>(client.GET('/api/v1/users/me/exercises'));
}

/**
 * Adds an exercise to your list.
 *
 * @param name 1 to 40 characters, not already in the list
 */
export function createExercise(name: string, client: ApiClient = api): Promise<Exercise> {
  return callApiAs<Exercise>(client.POST('/api/v1/users/me/exercises', { body: { name } }));
}

/** Deletes one of your own exercises; refused while a routine uses it. */
export function deleteExercise(id: string, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.DELETE('/api/v1/users/me/exercises/{id}', { params: { path: { id } } }));
}

/** Your routines and how many you can have. */
export function getRoutines(client: ApiClient = api): Promise<RoutineList> {
  return callApiAs<RoutineList>(client.GET('/api/v1/users/me/routines'));
}

/** One of your routines. */
export function getRoutine(id: string, client: ApiClient = api): Promise<Routine> {
  return callApiAs<Routine>(client.GET('/api/v1/users/me/routines/{id}', { params: { path: { id } } }));
}

/** Makes a routine. Refused at the routine limit. */
export function createRoutine(body: SaveRoutineRequest, client: ApiClient = api): Promise<Routine> {
  return callApiAs<Routine>(client.POST('/api/v1/users/me/routines', { body }));
}

/** Replaces one of your routines. */
export function updateRoutine(id: string, body: SaveRoutineRequest, client: ApiClient = api): Promise<Routine> {
  return callApiAs<Routine>(client.PUT('/api/v1/users/me/routines/{id}', { params: { path: { id } }, body }));
}

/** Deletes one of your routines. Workouts saved from it stay on the calendar. */
export function deleteRoutine(id: string, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.DELETE('/api/v1/users/me/routines/{id}', { params: { path: { id } } }));
}

/** A workout to fill in from a routine, starting from last time's numbers. */
export function getWorkoutDraft(routineId: string, client: ApiClient = api): Promise<WorkoutDraft> {
  return callApiAs<WorkoutDraft>(
    client.GET('/api/v1/users/me/routines/{id}/draft', { params: { path: { id: routineId } } }),
  );
}

/** Saves a finished workout to your calendar. */
export function saveWorkout(body: SaveWorkoutRequest, client: ApiClient = api): Promise<Workout> {
  return callApiAs<Workout>(client.POST('/api/v1/users/me/workouts', { body }));
}

/** One of your workouts. */
export function getWorkout(id: string, client: ApiClient = api): Promise<Workout> {
  return callApiAs<Workout>(client.GET('/api/v1/users/me/workouts/{id}', { params: { path: { id } } }));
}

/** Changes the day and sets of one of your workouts. */
export function updateWorkout(id: string, body: UpdateWorkoutRequest, client: ApiClient = api): Promise<Workout> {
  return callApiAs<Workout>(client.PUT('/api/v1/users/me/workouts/{id}', { params: { path: { id } }, body }));
}

/** Deletes one of your workouts. */
export function deleteWorkout(id: string, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.DELETE('/api/v1/users/me/workouts/{id}', { params: { path: { id } } }));
}

/**
 * Your workouts in one month.
 *
 * @param month `YYYY-MM`
 */
export function getCalendar(month: string, client: ApiClient = api): Promise<WorkoutCalendar> {
  return callApiAs<WorkoutCalendar>(client.GET('/api/v1/users/me/workouts/calendar', { params: { query: { month } } }));
}

/**
 * Your workouts on one day, in full.
 *
 * @param date `YYYY-MM-DD`
 */
export function getWorkoutDay(date: string, client: ApiClient = api): Promise<WorkoutDay> {
  return callApiAs<WorkoutDay>(client.GET('/api/v1/users/me/workouts', { params: { query: { date } } }));
}
