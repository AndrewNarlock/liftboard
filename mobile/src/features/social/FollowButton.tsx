import type { Relationship } from '@/api/schema';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { submitMessage } from '@/lib/forms';

import { followButtonState, useFollow, type FollowButtonState } from './useSocial';

const LABELS: Record<FollowButtonState, string> = {
  follow: 'Follow',
  followBack: 'Follow back',
  requested: 'Requested',
  following: 'Following',
  friends: 'Friends',
};

/** Props for {@link FollowButton}. */
export interface FollowButtonProps {
  readonly username: string;
  readonly relationship: Relationship;
}

/**
 * The Follow button with its four states (docs/PLAN.md section 14.1): Follow, Requested, Following
 * and Friends. Tapping Follow follows (or asks to, on a followers-only profile); tapping any other
 * state unfollows or withdraws the request.
 */
export function FollowButton({ username, relationship }: FollowButtonProps) {
  const state = followButtonState(relationship);
  const following = state === 'requested' || state === 'following' || state === 'friends';
  const mutation = useFollow(username);
  return (
    <>
      <PrimaryButton
        label={LABELS[state]}
        variant={following ? 'secondary' : 'primary'}
        loading={mutation.isPending}
        onPress={() => mutation.mutate(!following)}
      />
      <FormMessage message={mutation.isError ? submitMessage(mutation.error) : null} />
    </>
  );
}
