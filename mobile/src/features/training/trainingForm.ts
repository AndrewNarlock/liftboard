import type { ExerciseSets, SetInput } from '@/api/schema';
import { ApiFailure } from '@/api/errors';
import { submitMessage } from '@/lib/forms';
import { formatWeight, formatWeightNumber, KG_PER_LB, type WeightUnit } from '@/lib/units';

/** Most exercises in a routine or workout, as the server allows. */
export const MAX_EXERCISES = 20;
/** Most sets of one exercise, as the server allows. */
export const MAX_SETS = 10;
/** Longest routine or exercise name. */
export const MAX_NAME_LENGTH = 40;

/** One set row as typed, in the user's unit. */
export interface SetDraft {
  readonly weight: string;
  readonly reps: string;
}

/** One exercise in a routine or workout form. */
export interface ExerciseDraft {
  /** The exercise; missing in a past workout once the exercise was deleted. */
  readonly exerciseId?: string;
  readonly name: string;
  readonly sets: readonly SetDraft[];
}

/** A new set row: a copy of the last row, or blank weight with 8 reps for the first one. */
export function nextSet(sets: readonly SetDraft[]): SetDraft {
  const last = sets[sets.length - 1];
  return last ? { ...last } : { weight: '', reps: '8' };
}

/**
 * Turns sets from the API into rows to edit, in the user's unit.
 *
 * @param exercises exercises with weights in kilograms
 * @param unit the user's unit
 */
export function toDrafts(exercises: readonly ExerciseSets[], unit: WeightUnit): ExerciseDraft[] {
  return exercises.map((exercise) => ({
    exerciseId: exercise.exerciseId,
    name: exercise.name,
    sets: exercise.sets.map((set) => ({ weight: formatWeightNumber(set.weightKg, unit), reps: String(set.reps) })),
  }));
}

/**
 * Reads a typed weight as kilograms. Blank counts as 0, for body-weight exercises.
 *
 * @param text what was typed; a comma works as the decimal separator
 * @param unit the unit it was typed in
 * @returns kilograms rounded to 2 decimals, or null if it is not 0 to 1000 kg
 */
export function parseSetWeight(text: string, unit: WeightUnit): number | null {
  const trimmed = text.trim().replace(',', '.');
  const value = trimmed === '' ? 0 : Number(trimmed);
  if (!Number.isFinite(value) || value < 0) {
    return null;
  }
  const kg = Math.round((unit === 'KG' ? value : value * KG_PER_LB) * 100) / 100;
  return kg <= 1000 ? kg : null;
}

/**
 * Reads typed reps.
 *
 * @param text what was typed
 * @param min the fewest allowed: 1 in a routine, 0 in a workout (skipped)
 * @returns the reps, or null if it is not a whole number from `min` to 100
 */
export function parseReps(text: string, min: number): number | null {
  const trimmed = text.trim();
  if (!/^\d{1,3}$/.test(trimmed)) {
    return null;
  }
  const reps = Number(trimmed);
  return reps >= min && reps <= 100 ? reps : null;
}

/** The sets of every exercise, ready to send, or the first problem to show. */
export type SetsResult =
  | { readonly ok: true; readonly sets: SetInput[][] }
  | { readonly ok: false; readonly message: string };

/**
 * Checks every set row and converts them for the API.
 *
 * @param exercises the form's exercises
 * @param unit the unit weights were typed in
 * @param minReps 1 in a routine, 0 in a workout
 */
export function readSets(exercises: readonly ExerciseDraft[], unit: WeightUnit, minReps: number): SetsResult {
  if (exercises.length === 0) {
    return { ok: false, message: 'Add at least one exercise.' };
  }
  const all: SetInput[][] = [];
  for (const exercise of exercises) {
    if (exercise.sets.length === 0) {
      return { ok: false, message: `Add a set to ${exercise.name}.` };
    }
    const sets: SetInput[] = [];
    for (let i = 0; i < exercise.sets.length; i++) {
      const row = exercise.sets[i] as SetDraft;
      const weightKg = parseSetWeight(row.weight, unit);
      if (weightKg === null) {
        return { ok: false, message: `${exercise.name}, set ${i + 1}: enter a weight from 0 to ${unit === 'KG' ? '1000 kg' : '2204 lb'}.` };
      }
      const reps = parseReps(row.reps, minReps);
      if (reps === null) {
        return { ok: false, message: `${exercise.name}, set ${i + 1}: enter ${minReps} to 100 reps.` };
      }
      sets.push({ weightKg, reps });
    }
    all.push(sets);
  }
  return { ok: true, sets: all };
}

/**
 * Shows one set, as the day view lists it.
 *
 * @returns for example `60 kg × 8`, `Body weight × 12` or `Skipped`
 */
export function setText(set: { readonly weightKg: number; readonly reps: number }, unit: WeightUnit): string {
  if (set.reps === 0) {
    return 'Skipped';
  }
  return `${set.weightKg === 0 ? 'Body weight' : formatWeight(set.weightKg, unit)} × ${set.reps}`;
}

/**
 * The message for a failed tracker request. The server's own sentences (limits, taken names) are
 * shown as they are, and so is the first rejected field, since these forms check fields before
 * sending.
 */
export function trainingMessage(error: unknown): string {
  if (error instanceof ApiFailure && error.code === 'VALIDATION_FAILED') {
    const first = error.fieldErrors[0];
    if (first?.field === 'performedOn' && first.message.includes('workouts')) {
      return 'You can save up to 10 workouts a day.';
    }
    if (first?.field === 'performedOn') {
      return 'Pick a day that is not in the future.';
    }
    if (first?.field.endsWith('exerciseId')) {
      return 'One of the exercises is no longer in your list. Remove it and try again.';
    }
    return 'Some of the numbers were not accepted. Check them and try again.';
  }
  return submitMessage(error);
}

// ---- Days and months ----

const MONTH_NAMES = [
  'January',
  'February',
  'March',
  'April',
  'May',
  'June',
  'July',
  'August',
  'September',
  'October',
  'November',
  'December',
];
const DAY_NAMES = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];

/** Week day initials for the calendar header, Sunday first. */
export const WEEKDAY_INITIALS = ['S', 'M', 'T', 'W', 'T', 'F', 'S'] as const;

function pad(n: number): string {
  return n < 10 ? `0${n}` : String(n);
}

/** The phone's local calendar day, as `YYYY-MM-DD`. */
export function localDay(date: Date = new Date()): string {
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/** The month of a `YYYY-MM-DD` day, as `YYYY-MM`. */
export function monthOf(day: string): string {
  return day.slice(0, 7);
}

/**
 * Moves a month forward or back.
 *
 * @param month `YYYY-MM`
 * @param by how many months; negative goes back
 */
export function addMonths(month: string, by: number): string {
  const [year, m] = month.split('-').map(Number) as [number, number];
  const index = year * 12 + (m - 1) + by;
  return `${Math.floor(index / 12)}-${pad((index % 12) + 1)}`;
}

/**
 * Moves a day forward or back.
 *
 * @param day `YYYY-MM-DD`
 * @param by how many days; negative goes back
 */
export function addDays(day: string, by: number): string {
  const [year, month, date] = day.split('-').map(Number) as [number, number, number];
  return localDay(new Date(year, month - 1, date + by));
}

/** A month's title, for example `December 2026`. */
export function monthTitle(month: string): string {
  const [year, m] = month.split('-').map(Number) as [number, number];
  return `${MONTH_NAMES[m - 1]} ${year}`;
}

/** A day's title, for example `Monday, December 7`. */
export function dayTitle(day: string): string {
  const [year, month, date] = day.split('-').map(Number) as [number, number, number];
  const weekday = new Date(year, month - 1, date).getDay();
  return `${DAY_NAMES[weekday]}, ${MONTH_NAMES[month - 1]} ${date}`;
}

/** A short day, for example `Dec 7`. */
export function shortDay(day: string): string {
  const [, month, date] = day.split('-').map(Number) as [number, number, number];
  return `${(MONTH_NAMES[month - 1] as string).slice(0, 3)} ${date}`;
}

/**
 * The weeks of a month for a calendar grid, Sunday first. Days outside the month are null.
 *
 * @param month `YYYY-MM`
 * @returns rows of 7 cells, each a `YYYY-MM-DD` day or null
 */
export function monthGrid(month: string): (string | null)[][] {
  const [year, m] = month.split('-').map(Number) as [number, number];
  const first = new Date(year, m - 1, 1).getDay();
  const days = new Date(year, m, 0).getDate();
  const cells: (string | null)[] = Array.from({ length: first }, () => null);
  for (let d = 1; d <= days; d++) {
    cells.push(`${month}-${pad(d)}`);
  }
  while (cells.length % 7 !== 0) {
    cells.push(null);
  }
  const weeks: (string | null)[][] = [];
  for (let i = 0; i < cells.length; i += 7) {
    weeks.push(cells.slice(i, i + 7));
  }
  return weeks;
}
