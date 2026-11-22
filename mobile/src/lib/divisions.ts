import type { SignupRequest } from '@/api/schema';

/** Division values accepted by the API. */
export type Division = SignupRequest['division'];

/** The leaderboard divisions, as offered on every profile form (docs/PLAN.md section 4). */
export const DIVISIONS: readonly { value: Division; label: string }[] = [
  { value: 'MEN', label: 'Men' },
  { value: 'WOMEN', label: 'Women' },
  { value: 'OPEN', label: 'Open' },
];

/** Display names of the divisions. */
export const DIVISION_LABELS: Readonly<Record<Division, string>> = { MEN: 'Men', WOMEN: 'Women', OPEN: 'Open' };
