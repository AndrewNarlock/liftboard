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

import type { BoardType, Tier } from './labels';
import { getBeatThis, getBoardOptions, getGymRecords, getLeaderboard, getLifterStats, type BoardFilters } from './leaderboardApi';

/**
 * Cache keys. Everything starts with `leaderboard`, so logging or deleting a lift can refresh
 * every board, card, record and stat at once.
 */
export const leaderboardKeys = {
  all: ['leaderboard'] as const,
  board: (gymId: string, filters: BoardFilters) => ['leaderboard', 'board', gymId, filters] as const,
  beatThis: (gymId: string, board: BoardType, tier: Tier) => ['leaderboard', 'beat-this', gymId, board, tier] as const,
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

/** Loads the "Beat this" card for a board. */
export function useBeatThis(gymId: string, board: BoardType, tier: Tier): UseQueryResult<BeatThis, ApiFailure> {
  return useQuery<BeatThis, ApiFailure>({
    queryKey: leaderboardKeys.beatThis(gymId, board, tier),
    queryFn: () => getBeatThis(gymId, board, tier),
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
