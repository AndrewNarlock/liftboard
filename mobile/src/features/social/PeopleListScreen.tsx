import { ActivityIndicator, Pressable, Text } from 'react-native';

import type { Person } from '@/api/schema';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { useMyProfile } from '../profile/useMyProfile';

import { PersonRow } from './PersonRow';
import type { PeopleListKind } from './socialApi';
import { usePeople, usePersonAction, type PersonAction } from './useSocial';

const TITLES: Record<PeopleListKind, string> = {
  followers: 'Followers',
  following: 'Following',
  friends: 'Friends',
  requests: 'Follow requests',
  blocked: 'Blocked lifters',
};

const EMPTY: Record<PeopleListKind, string> = {
  followers: 'No followers yet.',
  following: 'Not following anyone yet.',
  friends: 'No friends yet. Friends are lifters you follow who follow you back.',
  requests: 'No requests waiting.',
  blocked: "You haven't blocked anyone.",
};

/** Props for {@link PeopleListScreen}. */
export interface PeopleListScreenProps {
  readonly kind: PeopleListKind;
  /** Whose followers or following; the others are always the signed-in user's own lists. */
  readonly username?: string;
}

/**
 * A list of lifters: someone's followers or following, or your friends, follow requests or blocked
 * lifters. Requests can be accepted or declined, your own followers removed, and blocked lifters
 * unblocked, without the other person being told.
 */
export function PeopleListScreen({ kind, username }: PeopleListScreenProps) {
  const { colors } = useTheme();
  const me = useMyProfile();
  const people = usePeople(kind, username);
  const act = usePersonAction();
  const list = people.data?.pages.flatMap((page) => page.people) ?? [];
  const ownFollowers = kind === 'followers' && me.data !== undefined && me.data.username === username;

  const actionsFor = (person: Person) => {
    const buttons: { action: PersonAction; label: string }[] =
      kind === 'requests'
        ? [
            { action: 'accept', label: 'Accept' },
            { action: 'decline', label: 'Decline' },
          ]
        : kind === 'blocked'
          ? [{ action: 'unblock', label: 'Unblock' }]
          : ownFollowers
            ? [{ action: 'removeFollower', label: 'Remove' }]
            : [];
    return buttons.length === 0
      ? undefined
      : buttons.map(({ action, label }) => (
          <Pressable
            key={action}
            accessibilityRole="button"
            accessibilityLabel={`${label} ${person.username}`}
            onPress={() => act.mutate({ action, username: person.username })}
            disabled={act.isPending}
            hitSlop={8}
          >
            <Text style={{ color: action === 'accept' ? colors.primary : colors.textMuted, fontWeight: '600' }}>{label}</Text>
          </Pressable>
        ));
  };

  return (
    <Screen title={TITLES[kind]} subtitle={username && (kind === 'followers' || kind === 'following') ? `@${username}` : undefined}>
      {people.isPending ? <ActivityIndicator accessibilityLabel="Loading people" color={colors.primary} /> : null}
      {people.isError ? (
        <FormMessage message={people.error.status === 403 ? 'This profile is private.' : submitMessage(people.error)} />
      ) : null}
      <FormMessage message={act.isError ? submitMessage(act.error) : null} />
      {people.isSuccess && list.length === 0 ? <Text style={{ color: colors.textMuted }}>{EMPTY[kind]}</Text> : null}
      {list.map((person) => (
        <PersonRow
          key={person.username}
          username={person.username}
          displayName={person.displayName}
          avatarUrl={person.avatarUrl}
          linked={kind !== 'blocked'}
          actions={actionsFor(person)}
        />
      ))}
      {people.hasNextPage ? (
        <PrimaryButton label="Show more" variant="secondary" loading={people.isFetchingNextPage} onPress={() => void people.fetchNextPage()} />
      ) : null}
    </Screen>
  );
}
