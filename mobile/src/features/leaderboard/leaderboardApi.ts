import { callApiAs } from '@/api/call';
import { api, type ApiClient } from '@/api/client';
import type { BeatThis, Board, BoardOptions, GymRecords, LifterStats } from '@/api/schema';
import type { Division } from '@/lib/divisions';

import type { AgeGroup, BoardType, Tier, TimeRange } from './labels';

/** Calls to the leaderboard endpoints. Every function throws `ApiFailure` on failure. */

/** Which board to show and how to filter it. `null` means "all". */
export interface BoardFilters {
  readonly board: BoardType;
  readonly tier: Tier;
  /** Only men or only women; `null` (or `OPEN`) is the open board, which includes everyone. */
  readonly division: Division | null;
  readonly ageGroup: AgeGroup | null;
  /** A weight class code such as `83` or `120+`, of the division (the open classes without one). */
  readonly weightClass: string | null;
  /** Use the signed-in lifter's own division, age group and weight class in place of the three above. */
  readonly myBracket: boolean;
  readonly range: TimeRange;
  readonly singlesOnly: boolean;
}

/** A board with no filters: everyone, all time, any reps. */
export function defaultFilters(board: BoardType = 'SQUAT'): BoardFilters {
  return {
    board,
    tier: 'UNVERIFIED',
    division: null,
    ageGroup: null,
    weightClass: null,
    myBracket: false,
    range: 'ALL_TIME',
    singlesOnly: false,
  };
}

/** The query both the board and its "Beat this" card are read with, so they always agree. */
function filterQuery(filters: BoardFilters) {
  return {
    board: filters.board,
    tier: filters.tier,
    range: filters.range,
    singlesOnly: filters.singlesOnly,
    ...(filters.myBracket ? { myBracket: true } : {}),
    ...(!filters.myBracket && filters.division ? { division: filters.division } : {}),
    ...(!filters.myBracket && filters.ageGroup ? { ageGroup: filters.ageGroup } : {}),
    ...(!filters.myBracket && filters.weightClass ? { weightClass: filters.weightClass } : {}),
  };
}

/**
 * One page of a gym's board, with the caller's own row.
 *
 * @param gymId the gym
 * @param filters the board and its filters
 * @param cursor the previous page's `nextCursor`, for the next page
 * @param limit rows per page; the server's default when left out
 */
export function getLeaderboard(
  gymId: string,
  filters: BoardFilters,
  cursor?: string,
  limit?: number,
  client: ApiClient = api,
): Promise<Board> {
  const query = { ...filterQuery(filters), ...(cursor ? { cursor } : {}), ...(limit ? { limit } : {}) };
  return callApiAs<Board>(client.GET('/api/v1/gyms/{id}/leaderboard', { params: { path: { id: gymId }, query } }));
}

/**
 * Where the caller stands on a board, with the same filters as the board, and what they need to
 * take first place.
 */
export function getBeatThis(gymId: string, filters: BoardFilters, client: ApiClient = api): Promise<BeatThis> {
  return callApiAs<BeatThis>(
    client.GET('/api/v1/gyms/{id}/leaderboard/beat-this', { params: { path: { id: gymId }, query: filterQuery(filters) } }),
  );
}

/** Who holds first place for each lift at a gym. */
export function getGymRecords(gymId: string, client: ApiClient = api): Promise<GymRecords> {
  return callApiAs<GymRecords>(client.GET('/api/v1/gyms/{id}/records', { params: { path: { id: gymId } } }));
}

/** Age groups, weight classes per division, and whether the Verified board is on. */
export function getBoardOptions(client: ApiClient = api): Promise<BoardOptions> {
  return callApiAs<BoardOptions>(client.GET('/api/v1/leaderboard/options'));
}

/** A lifter's bests, progress and gym records. */
export function getLifterStats(username: string, client: ApiClient = api): Promise<LifterStats> {
  return callApiAs<LifterStats>(client.GET('/api/v1/users/{username}/lift-stats', { params: { path: { username } } }));
}
