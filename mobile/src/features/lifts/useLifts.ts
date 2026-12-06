import {
  useInfiniteQuery,
  useMutation,
  useQueryClient,
  type InfiniteData,
  type QueryClient,
  type UseInfiniteQueryResult,
} from '@tanstack/react-query';

import type { ApiFailure } from '@/api/errors';
import type { Lift, LiftPage, LogLiftRequest } from '@/api/schema';

import { defaultFilters, getLeaderboard } from '../leaderboard/leaderboardApi';
import { leaderboardKeys } from '../leaderboard/useLeaderboard';
import { myProfileQueryKey } from '../profile/useMyProfile';
import { refreshProgress } from '../progress/useProgress';

import { deleteLift, getUserLifts, logLift } from './liftsApi';

/** Cache keys for lift history. */
export const liftKeys = {
  all: ['lifts'] as const,
  history: (username: string) => ['lifts', 'history', username] as const,
};

/** A logged lift, and where it put the lifter on that gym's all-time board. */
export interface LoggedLift {
  readonly lift: Lift;
  /** The lifter's rank on the Unverified all-time board, or `null` if they are hidden from boards. */
  readonly rank: number | null;
}

/** Everything that changes when a lift is logged or deleted. */
function refreshAfterLiftChange(queryClient: QueryClient): void {
  void queryClient.invalidateQueries({ queryKey: leaderboardKeys.all });
  void queryClient.invalidateQueries({ queryKey: liftKeys.all });
  void queryClient.invalidateQueries({ queryKey: myProfileQueryKey });
  refreshProgress(queryClient);
}

/**
 * Logs a lift, then reads the lifter's new rank on that board so the app can show it. A failed rank
 * lookup does not fail the logging: the lift is saved either way.
 */
export function useLogLift() {
  const queryClient = useQueryClient();
  return useMutation<LoggedLift, ApiFailure, LogLiftRequest>({
    mutationFn: async (body) => {
      const lift = await logLift(body);
      let rank: number | null = null;
      try {
        const board = await getLeaderboard(lift.gymId, defaultFilters(lift.liftType), undefined, 1);
        rank = board.viewer?.rank ?? null;
      } catch {
        rank = null;
      }
      return { lift, rank };
    },
    onSuccess: () => refreshAfterLiftChange(queryClient),
  });
}

/** Deletes one of the signed-in user's lifts. */
export function useDeleteLift() {
  const queryClient = useQueryClient();
  return useMutation<void, ApiFailure, string>({
    mutationFn: (id) => deleteLift(id),
    onSuccess: () => refreshAfterLiftChange(queryClient),
  });
}

/** Loads a user's lift history a page at a time, newest first. */
export function useLiftHistory(username: string): UseInfiniteQueryResult<InfiniteData<LiftPage>, ApiFailure> {
  return useInfiniteQuery<LiftPage, ApiFailure, InfiniteData<LiftPage>, ReturnType<typeof liftKeys.history>, string | undefined>({
    queryKey: liftKeys.history(username),
    queryFn: ({ pageParam }) => getUserLifts(username, pageParam),
    initialPageParam: undefined,
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  });
}
