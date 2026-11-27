import type { Board, BoardRow, LiftBest, operations } from '@/api/schema';

/** The boards a gym has. */
export type BoardType = Board['board'];
/** Verified or Unverified board. */
export type Tier = Board['tier'];
/** Leaderboard age groups. */
export type AgeGroup = NonNullable<BoardRow['ageGroup']>;
/** The four ranked lifts. */
export type LiftType = LiftBest['liftType'];
/** How far back a board looks. */
export type TimeRange = NonNullable<operations['getLeaderboard']['parameters']['query']['range']>;

/** Names of the boards. */
export const BOARD_LABELS: Readonly<Record<BoardType, string>> = {
  SQUAT: 'Squat',
  BENCH: 'Bench',
  DEADLIFT: 'Deadlift',
  OHP: 'Overhead press',
  TOTAL: 'Total',
};

/** The boards in display order, with short names that fit side by side. */
export const BOARD_CHOICES: readonly { value: BoardType; label: string }[] = [
  { value: 'SQUAT', label: 'Squat' },
  { value: 'BENCH', label: 'Bench' },
  { value: 'DEADLIFT', label: 'Deadlift' },
  { value: 'OHP', label: 'OHP' },
  { value: 'TOTAL', label: 'Total' },
];

/** The ranked lifts in display order. */
export const LIFT_TYPES: readonly LiftType[] = ['SQUAT', 'BENCH', 'DEADLIFT', 'OHP'];

/** Time ranges with their names. */
export const RANGE_CHOICES: readonly { value: TimeRange; label: string }[] = [
  { value: 'ALL_TIME', label: 'All time' },
  { value: 'THIS_YEAR', label: 'This year' },
  { value: 'THIS_MONTH', label: 'This month' },
];

/**
 * Shows an age group the way people say it.
 *
 * @param group for example `AGE_30_34` or `AGE_60_PLUS`
 * @returns for example `30-34` or `60+`
 */
export function ageGroupLabel(group: AgeGroup): string {
  return group.replace('AGE_', '').replace('_PLUS', '+').replace('_', '-');
}

/**
 * The bracket shown on a row, for example `30-34 · 83 kg`. Empty when the lifter hides it.
 *
 * @param row a board row
 */
export function bracketLabel(row: Pick<BoardRow, 'ageGroup' | 'weightClass'>): string {
  const parts: string[] = [];
  if (row.ageGroup) {
    parts.push(ageGroupLabel(row.ageGroup));
  }
  if (row.weightClass) {
    parts.push(`${row.weightClass} kg`);
  }
  return parts.join(' · ');
}

/**
 * Turns a rank into an ordinal.
 *
 * @param n a positive whole number
 * @returns for example `1st`, `2nd`, `3rd`, `11th`, `22nd`
 */
export function ordinal(n: number): string {
  const lastTwo = n % 100;
  if (lastTwo >= 11 && lastTwo <= 13) {
    return `${n}th`;
  }
  switch (n % 10) {
    case 1:
      return `${n}st`;
    case 2:
      return `${n}nd`;
    case 3:
      return `${n}rd`;
    default:
      return `${n}th`;
  }
}
