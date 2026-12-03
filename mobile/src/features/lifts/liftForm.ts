import type { BoardRow, LogLiftRequest } from '@/api/schema';
import { compactErrors, type FieldErrors } from '@/lib/forms';
import { parseWeight, type WeightUnit } from '@/lib/units';

import type { LiftType } from '../leaderboard/labels';

/**
 * Lift form rules that mirror the server's (docs/PLAN.md section 5.4), so most mistakes are caught
 * before anything is sent. The server always checks again.
 */

/** The heaviest weight the server accepts for each lift, in kilograms. */
export const LIFT_CEILINGS_KG: Readonly<Record<LiftType, number>> = { SQUAT: 600, BENCH: 450, DEADLIFT: 600 };

/** A body weight older than this must be recorded again before logging a lift. */
export const BODY_WEIGHT_MAX_AGE_DAYS = 30;

/** Names of the lifts as the form shows them. */
export const LIFT_CHOICES: readonly { value: LiftType; label: string }[] = [
  { value: 'SQUAT', label: 'Squat' },
  { value: 'BENCH', label: 'Bench' },
  { value: 'DEADLIFT', label: 'Deadlift' },
];

/** What the user typed. */
export interface LiftFormValues {
  readonly liftType: LiftType | null;
  readonly weight: string;
  readonly reps: string;
  readonly bodyWeight: string;
  readonly note: string;
}

/**
 * Whether a body weight is recent enough to log a lift with.
 *
 * @param recordedAt when it was measured, from the profile; `null` when none was recorded
 * @param now the current time; tests pass their own
 */
export function isBodyWeightFresh(recordedAt: string | null | undefined, now: Date = new Date()): boolean {
  if (!recordedAt) {
    return false;
  }
  const age = now.getTime() - new Date(recordedAt).getTime();
  return age < BODY_WEIGHT_MAX_AGE_DAYS * 24 * 60 * 60 * 1000;
}

/** Rounds kilograms to 2 decimals, as the server stores them. */
function roundKg(kg: number): number {
  return Math.round(kg * 100) / 100;
}

/**
 * Checks the form and builds the request.
 *
 * @param values what was typed
 * @param unit the unit weights were typed in
 * @param latestBodyWeightKg the body weight on the profile, or `null`
 * @param bodyWeightFresh whether that weight is recent enough
 * @returns the field problems, and the request when there are none
 */
export function checkLiftForm(
  values: LiftFormValues,
  unit: WeightUnit,
  latestBodyWeightKg: number | null,
  bodyWeightFresh: boolean,
): { errors: FieldErrors; request?: Omit<LogLiftRequest, 'gymId'> } {
  const unitName = unit === 'KG' ? 'kg' : 'lb';
  const weightKg = parseWeight(values.weight, unit);
  const reps = Number(values.reps.trim());
  const bodyWeightKg = values.bodyWeight.trim() === '' ? null : parseWeight(values.bodyWeight, unit);
  const note = values.note.trim();

  let weightProblem: string | undefined;
  if (weightKg === null) {
    weightProblem = `Enter the weight in ${unitName}.`;
  } else if (values.liftType && (weightKg < 1 || weightKg > LIFT_CEILINGS_KG[values.liftType])) {
    weightProblem = 'That weight is outside what this lift allows.';
  }
  let bodyWeightProblem: string | undefined;
  if (bodyWeightKg === null && values.bodyWeight.trim() !== '') {
    bodyWeightProblem = `Enter your body weight in ${unitName}.`;
  } else if (bodyWeightKg !== null && (bodyWeightKg < 25 || bodyWeightKg > 350)) {
    bodyWeightProblem = 'Enter a body weight between 25 and 350 kg (55 and 771 lb).';
  } else if (bodyWeightKg === null && !bodyWeightFresh) {
    bodyWeightProblem = 'Enter your body weight. It places your lift in the right weight class.';
  }

  const errors = compactErrors({
    liftType: values.liftType ? undefined : 'Choose a lift.',
    weightKg: weightProblem,
    reps: Number.isInteger(reps) && reps >= 1 && reps <= 10 ? undefined : 'Enter 1 to 10 reps.',
    bodyWeightKg: bodyWeightProblem,
    note: note.length > 280 ? 'Use at most 280 characters.' : undefined,
  });
  if (Object.keys(errors).length > 0 || !values.liftType || weightKg === null) {
    return { errors };
  }
  // Only send a body weight when it is new information, so the history is not filled with repeats.
  const sendBodyWeight =
    bodyWeightKg !== null && (!bodyWeightFresh || latestBodyWeightKg === null || roundKg(bodyWeightKg) !== roundKg(latestBodyWeightKg));
  return {
    errors,
    request: {
      liftType: values.liftType,
      weightKg: roundKg(weightKg),
      reps,
      ...(note ? { note } : {}),
      ...(sendBodyWeight && bodyWeightKg !== null ? { bodyWeightKg: roundKg(bodyWeightKg) } : {}),
    },
  };
}

/**
 * Rounds half away from zero to some decimal places, like the server's `HALF_UP`. The small nudge
 * stops values such as 1.005, stored as 1.00499..., from rounding down.
 */
function roundHalfUp(value: number, places: number): number {
  const scale = 10 ** places;
  return Math.round(value * scale + 1e-9) / scale;
}

/**
 * The estimated one-rep max, with the server's Epley formula, so the form can show it before the
 * lift is sent. The server's own number is the one that counts.
 *
 * @param weightKg the weight lifted
 * @param reps the reps done, 1 to 10
 * @returns the weight itself for a single, otherwise `weight × (1 + reps / 30)`, to 2 decimals
 */
export function estimateOneRepMaxKg(weightKg: number, reps: number): number {
  if (reps === 1) {
    return weightKg;
  }
  return roundHalfUp(weightKg * (1 + roundHalfUp(reps / 30, 4)), 2);
}

/** Where a new lift would land on a gym's board, worked out from the board's first page. */
export type RankPreview =
  /** It would be the gym record. */
  | { readonly kind: 'record' }
  /** It would put the lifter at this rank. */
  | { readonly kind: 'place'; readonly rank: number }
  /** The lifter's best on the board is already as good, so their rank stays. */
  | { readonly kind: 'unchanged'; readonly bestKg: number; readonly rank: number }
  /** It lands below the first page, so the rank is not known yet. */
  | { readonly kind: 'unknown' };

/**
 * Previews the rank a lift would reach, from the first page of the board it joins. Boards rank by
 * the weight lifted, then by reps; a full tie goes to the lift logged first, so it counts as ahead.
 *
 * @param board the board's first page, with the lifter's own row
 * @param weightKg the new lift's weight
 * @param reps the new lift's reps
 */
export function previewRank(
  board: { readonly rows: readonly BoardRow[]; readonly viewer?: BoardRow; readonly nextCursor?: string },
  weightKg: number,
  reps: number,
): RankPreview {
  const { viewer } = board;
  if (viewer && atLeastAsGood(viewer, weightKg, reps)) {
    return { kind: 'unchanged', bestKg: viewer.scoreKg, rank: viewer.rank };
  }
  const others = board.rows.filter((row) => !row.isViewer);
  const ahead = others.filter((row) => atLeastAsGood(row, weightKg, reps)).length;
  if (ahead === others.length && board.nextCursor) {
    return { kind: 'unknown' };
  }
  return ahead === 0 ? { kind: 'record' } : { kind: 'place', rank: ahead + 1 };
}

/** Whether a board row ranks at or above a set of this weight and reps. */
function atLeastAsGood(row: BoardRow, weightKg: number, reps: number): boolean {
  return row.scoreKg > weightKg || (row.scoreKg === weightKg && (row.reps ?? 0) >= reps);
}
