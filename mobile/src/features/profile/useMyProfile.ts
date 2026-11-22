import { useMutation, useQuery, useQueryClient, type UseQueryResult } from '@tanstack/react-query';

import type { ApiFailure } from '@/api/errors';
import type { MyProfile, UpdateProfileRequest } from '@/api/schema';

import { getMyProfile, updateMyProfile } from './profileApi';

/** Cache key for the signed-in user's profile. */
export const myProfileQueryKey = ['profile', 'me'] as const;

/** Loads the signed-in user's profile and keeps it in the query cache. */
export function useMyProfile(): UseQueryResult<MyProfile, ApiFailure> {
  return useQuery<MyProfile, ApiFailure>({ queryKey: myProfileQueryKey, queryFn: () => getMyProfile() });
}

/** Saves profile changes and puts the server's answer straight into the cache. */
export function useUpdateMyProfile() {
  const queryClient = useQueryClient();
  return useMutation<MyProfile, ApiFailure, UpdateProfileRequest>({
    mutationFn: (changes) => updateMyProfile(changes),
    onSuccess: (profile) => queryClient.setQueryData(myProfileQueryKey, profile),
  });
}
