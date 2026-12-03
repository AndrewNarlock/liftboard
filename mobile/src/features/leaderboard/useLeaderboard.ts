import {
  keepPreviousData,
  useInfiniteQuery,
  useQuery,
  type InfiniteData,
  type UseInfiniteQueryResult,
  type UseQueryResult,
} from '@tanstack/react-query';

import type { ApiFailure } from '@/api/errors';
import type { BeatThis, Board, BoardOptions, GymRecords, LifterStats } from '@/api/schema';

import type { LiftType } from './labels';
import {
  defaultFilters,
  getBeatThis,
  getBoardOptions,
  getGymRecords,
  getLeaderboard,
  getLifterStats,
  type BoardFilters,
} from './leaderboardApi';

/**
 * Cache keys. Everything starts with `leaderboard`, so logging or deleting a lift can refresh
 * every board, card, record and stat at once.
 */
export const leaderboardKeys = {
  all: ['leaderboard'] as const,
  board: (gymId: string, filters: BoardFilters) => ['leaderboard', 'board', gymId, filters] as const,
  beatThis: (gymId: string, filters: BoardFilters) => ['leaderboard', 'beat-this', gymId, filters] as const,
  records: (gymId: string) => ['leaderboard', 'records', gymId] as const,
  options: ['leaderboard', 'options'] as const,
  stats: (username: string) => ['leaderboard', 'stats', username] as const,
};

/**
 * Loads a gym's board one page at a time. While new filters load, the previous rows stay on screen.
 *
 * @param gymId the gym
 * @param filters the board and its filters
 */
export function useBoard(gymId: string, filters: BoardFilters): UseInfiniteQueryResult<InfiniteData<Board>, ApiFailure> {
  return useInfiniteQuery<Board, ApiFailure, InfiniteData<Board>, ReturnType<typeof leaderboardKeys.board>, string | undefined>({
    queryKey: leaderboardKeys.board(gymId, filters),
    queryFn: ({ pageParam }) => getLeaderboard(gymId, filters, pageParam),
    initialPageParam: undefined,
    getNextPageParam: (last) => last.nextCursor ?? undefined,
    placeholderData: keepPreviousData,
  });
}

/**
 * Loads the first page of a gym's all-time Unverified board for one lift, the board a new lift
 * joins, so the lift form can preview the rank. Waits until both the gym and the lift are known.
 */
export function useBoardTop(gymId: string | null, liftType: LiftType | null): UseQueryResult<Board, ApiFailure> {
  return useQuery<Board, ApiFailure>({
    queryKey: ['leaderboard', 'top', gymId, liftType],
    queryFn: () => getLeaderboard(gymId as string, defaultFilters(liftType as LiftType)),
    enabled: gymId !== null && liftType !== null,
    staleTime: 60_000,
  });
}

/** Loads the "Beat this" card for a board, with the same filters as the board. */
export function useBeatThis(gymId: string, filters: BoardFilters): UseQueryResult<BeatThis, ApiFailure> {
  return useQuery<BeatThis, ApiFailure>({
    queryKey: leaderboardKeys.beatThis(gymId, filters),
    queryFn: () => getBeatThis(gymId, filters),
    placeholderData: keepPreviousData,
  });
}

/** Loads a gym's record holders. */
export function useGymRecords(gymId: string): UseQueryResult<GymRecords, ApiFailure> {
  return useQuery<GymRecords, ApiFailure>({ queryKey: leaderboardKeys.records(gymId), queryFn: () => getGymRecords(gymId) });
}

/** Loads the filter choices. They change only with a server release, so they stay fresh for an hour. */
export function useBoardOptions(): UseQueryResult<BoardOptions, ApiFailure> {
  return useQuery<BoardOptions, ApiFailure>({
    queryKey: leaderboardKeys.options,
    queryFn: () => getBoardOptions(),
    staleTime: 60 * 60_000,
  });
}

/** Loads a lifter's stats. */
export function useLifterStats(username: string): UseQueryResult<LifterStats, ApiFailure> {
  return useQuery<LifterStats, ApiFailure>({ queryKey: leaderboardKeys.stats(username), queryFn: () => getLifterStats(username) });
}
