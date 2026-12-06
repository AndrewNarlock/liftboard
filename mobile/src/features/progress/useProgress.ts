import { useMutation, useQuery, useQueryClient, type QueryClient } from '@tanstack/react-query';
import { useEffect } from 'react';

import type { ApiFailure } from '@/api/errors';
import type { AchievementsPage, MyProgress } from '@/api/schema';

import { getAchievements, getMyProgress, markProgressSeen, setShowcase, setTimeZone } from './progressApi';

/** Query keys for levels and achievements. */
export const progressKeys = {
  all: ['progress'] as const,
  mine: ['progress', 'mine'] as const,
  page: (username: string) => ['progress', 'page', username.toLowerCase()] as const,
};

/**
 * Re-reads levels and badges after something that can earn XP: a lift, a post or a follow. The
 * server works them out right after the change is saved, so a fresh read already has them.
 *
 * @param queryClient the app's query client
 */
export function refreshProgress(queryClient: QueryClient): void {
  void queryClient.invalidateQueries({ queryKey: progressKeys.all });
}

/** The signed-in user's level, and new badges and level-ups to celebrate. */
export function useMyProgress() {
  return useQuery<MyProgress, ApiFailure>({ queryKey: progressKeys.mine, queryFn: () => getMyProgress() });
}

/**
 * Someone's achievements page.
 *
 * @param username whose page; nothing is loaded while it is empty
 */
export function useAchievements(username: string | undefined) {
  return useQuery<AchievementsPage, ApiFailure>({
    queryKey: progressKeys.page(username ?? ''),
    queryFn: () => getAchievements(username as string),
    enabled: !!username,
  });
}

/** Marks new badges and level-ups as shown. */
export function useMarkProgressSeen() {
  const queryClient = useQueryClient();
  return useMutation<void, ApiFailure, void>({
    mutationFn: () => markProgressSeen(),
    onSuccess: () => {
      queryClient.setQueryData<MyProgress>(progressKeys.mine, (old) =>
        old ? { ...old, unseen: [], levelUpFrom: undefined } : old,
      );
    },
  });
}

/**
 * Changes the badges under your name.
 *
 * @param username your username, for refreshing your page
 */
export function useSetShowcase(username: string) {
  const queryClient = useQueryClient();
  return useMutation<AchievementsPage, ApiFailure, readonly string[]>({
    mutationFn: (keys) => setShowcase(keys),
    onSuccess: (page) => {
      queryClient.setQueryData(progressKeys.page(username), page);
    },
  });
}

/**
 * Returns the phone's IANA time zone, or undefined if the JavaScript engine cannot tell.
 */
export function deviceTimeZone(): string | undefined {
  try {
    const zone = Intl.DateTimeFormat().resolvedOptions().timeZone;
    return typeof zone === 'string' && zone.length > 0 ? zone : undefined;
  } catch {
    return undefined;
  }
}

/**
 * Sends the phone's time zone once each time the app starts signed in. Failures are ignored: the
 * server keeps the last zone it had, or UTC.
 */
export function useTimeZoneSync(): void {
  useEffect(() => {
    const zone = deviceTimeZone();
    if (zone) {
      setTimeZone(zone).catch(() => undefined);
    }
  }, []);
}
