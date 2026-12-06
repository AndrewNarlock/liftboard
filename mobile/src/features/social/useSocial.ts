import { useInfiniteQuery, useMutation, useQueryClient, type InfiniteData, type UseInfiniteQueryResult } from '@tanstack/react-query';

import type { ApiFailure } from '@/api/errors';
import type { PeoplePage, PublicProfile, Relationship } from '@/api/schema';

import { feedKeys } from '../feed/useFeed';
import { leaderboardKeys } from '../leaderboard/useLeaderboard';
import { myProfileQueryKey } from '../profile/useMyProfile';
import { refreshProgress } from '../progress/useProgress';

import { acceptRequest, block, declineRequest, follow, getPeople, removeFollower, unblock, unfollow, type PeopleListKind } from './socialApi';

/** Cache keys for social lists. Profiles live under `['profile', 'user', username]`. */
export const socialKeys = {
  all: ['people'] as const,
  list: (kind: PeopleListKind, username?: string) => ['people', kind, username ?? 'me'] as const,
};

/** The cache key of another lifter's profile (see `PublicProfileScreen`). */
export function profileKey(username: string) {
  return ['profile', 'user', username] as const;
}

/** What the Follow button says for a relationship. */
export type FollowButtonState = 'follow' | 'requested' | 'following' | 'friends' | 'followBack';

/** Picks the Follow button's state (docs/PLAN.md section 14.1: Follow, Requested, Following, Friends). */
export function followButtonState(relationship: Relationship): FollowButtonState {
  if (relationship.friends) {
    return 'friends';
  }
  if (relationship.following === 'ACCEPTED') {
    return 'following';
  }
  if (relationship.following === 'REQUESTED') {
    return 'requested';
  }
  return relationship.followedBy === 'ACCEPTED' ? 'followBack' : 'follow';
}

/**
 * Follows or unfollows a lifter (or withdraws a request). The profile's relationship updates from
 * the server's answer, and counts and the feed refresh.
 */
export function useFollow(username: string) {
  const queryClient = useQueryClient();
  return useMutation<Relationship, ApiFailure, boolean>({
    mutationFn: (shouldFollow) => (shouldFollow ? follow(username) : unfollow(username)),
    onSuccess: (relationship) => {
      queryClient.setQueryData<PublicProfile>(profileKey(username), (profile) => (profile ? { ...profile, relationship } : profile));
      void queryClient.invalidateQueries({ queryKey: profileKey(username) });
      void queryClient.invalidateQueries({ queryKey: myProfileQueryKey });
      void queryClient.invalidateQueries({ queryKey: feedKeys.all });
      void queryClient.invalidateQueries({ queryKey: socialKeys.all });
      refreshProgress(queryClient);
    },
  });
}

/** Blocks or unblocks a lifter. Afterwards their profile, posts and board rows refresh. */
export function useBlock(username: string) {
  const queryClient = useQueryClient();
  return useMutation<void, ApiFailure, boolean>({
    mutationFn: (shouldBlock) => (shouldBlock ? block(username) : unblock(username)),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: profileKey(username) });
      void queryClient.invalidateQueries({ queryKey: myProfileQueryKey });
      void queryClient.invalidateQueries({ queryKey: feedKeys.all });
      void queryClient.invalidateQueries({ queryKey: socialKeys.all });
      void queryClient.invalidateQueries({ queryKey: leaderboardKeys.all });
    },
  });
}

/** What can be done to someone in a list: accept or decline their request, or remove them as a follower. */
export type PersonAction = 'accept' | 'decline' | 'removeFollower' | 'unblock';

/** Acts on a person in one of the signed-in user's lists, then refreshes the lists and counts. */
export function usePersonAction() {
  const queryClient = useQueryClient();
  return useMutation<void, ApiFailure, { action: PersonAction; username: string }>({
    mutationFn: ({ action, username }) => {
      switch (action) {
        case 'accept':
          return acceptRequest(username);
        case 'decline':
          return declineRequest(username);
        case 'removeFollower':
          return removeFollower(username);
        case 'unblock':
          return unblock(username);
      }
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: socialKeys.all });
      void queryClient.invalidateQueries({ queryKey: myProfileQueryKey });
      void queryClient.invalidateQueries({ queryKey: ['profile', 'user'] });
    },
  });
}

/** Loads a list of people a page at a time. */
export function usePeople(kind: PeopleListKind, username?: string): UseInfiniteQueryResult<InfiniteData<PeoplePage>, ApiFailure> {
  return useInfiniteQuery<PeoplePage, ApiFailure, InfiniteData<PeoplePage>, ReturnType<typeof socialKeys.list>, string | undefined>({
    queryKey: socialKeys.list(kind, username),
    queryFn: ({ pageParam }) => getPeople(kind, username, pageParam),
    initialPageParam: undefined,
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  });
}
