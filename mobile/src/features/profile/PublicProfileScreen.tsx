import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, Pressable, Text, View } from 'react-native';

import type { ApiFailure } from '@/api/errors';
import type { PublicProfile } from '@/api/schema';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { DIVISION_LABELS } from '@/lib/divisions';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { UserPosts } from '../feed/UserPosts';
import { LifterStatsView } from '../leaderboard/LifterStatsView';
import { LiftHistory } from '../lifts/LiftHistory';
import { ShowcaseRow } from '../progress/ShowcaseRow';
import { useAchievements } from '../progress/useProgress';
import { FollowButton } from '../social/FollowButton';
import { FollowCounts } from '../social/FollowCounts';
import { ReportLink } from '../safety/ReportLink';
import { profileKey, useBlock } from '../social/useSocial';

import { ProfileHeader } from './ProfileHeader';
import { getProfile } from './profileApi';
import { useMyProfile } from './useMyProfile';

/** Props for {@link PublicProfileScreen}. */
export interface PublicProfileScreenProps {
  readonly username: string;
}

/**
 * Another lifter's profile: name, picture, level, bio, division, follow counts, the badges they
 * picked for show, and the Follow button, then their stats, lifts and posts. A followers-only profile shows only the name, picture and counts
 * until you follow it. You can block the lifter from here; they are not told.
 */
export function PublicProfileScreen({ username }: PublicProfileScreenProps) {
  const { colors } = useTheme();
  const me = useMyProfile();
  const unit = me.data?.unitPreference ?? 'KG';
  const { data: profile, error, isPending, refetch, isRefetching } = useQuery<PublicProfile, ApiFailure>({
    queryKey: profileKey(username),
    queryFn: () => getProfile(username),
  });
  const progress = useAchievements(username);

  if (isPending) {
    return (
      <Screen edges={['left', 'right', 'bottom']}>
        <ActivityIndicator accessibilityLabel="Loading profile" color={colors.text} />
      </Screen>
    );
  }
  if (error || !profile) {
    return (
      <Screen title="Lifter" edges={['left', 'right', 'bottom']}>
        <FormMessage message={error?.status === 404 ? 'This lifter is not available.' : submitMessage(error)} />
        {error?.status === 404 ? null : <PrimaryButton label="Try again" onPress={() => void refetch()} loading={isRefetching} />}
      </Screen>
    );
  }

  const name = profile.displayName ?? profile.username;
  return (
    <Screen edges={['left', 'right', 'bottom']}>
      <ProfileHeader
        name={name}
        username={profile.username}
        avatarUrl={profile.avatarUrl}
        bio={profile.bio}
        note={profile.relationship.followedBy === 'ACCEPTED' && !profile.relationship.friends ? 'Follows you' : undefined}
        chips={profile.division ? [DIVISION_LABELS[profile.division]] : []}
        level={progress.data?.level.level}
      />
      <FollowCounts
        username={profile.username}
        followers={profile.followersCount}
        following={profile.followingCount}
        friends={profile.friendsCount}
        canOpen={!profile.isPrivate}
        isSelf={profile.isSelf}
      />
      {progress.data?.visible ? (
        <ShowcaseRow
          showcase={progress.data.showcase}
          username={profile.username}
          isSelf={profile.isSelf}
          earnedCount={progress.data.earnedCount}
        />
      ) : null}
      {profile.isSelf ? null : <FollowButton username={profile.username} relationship={profile.relationship} />}
      {profile.isPrivate ? (
        <FormMessage
          tone="info"
          message={
            profile.relationship.following === 'REQUESTED'
              ? 'Request sent. You will see their lifts and posts once they accept.'
              : "This profile is private. Follow to ask to see this lifter's lifts and posts."
          }
        />
      ) : (
        <>
          <LifterStatsView username={profile.username} unit={unit} />
          <LiftHistory username={profile.username} unit={unit} canDelete={profile.isSelf} />
          <UserPosts username={profile.username} unit={unit} />
        </>
      )}
      {profile.isSelf ? null : (
        <View style={{ alignItems: 'center' }}>
          <ReportLink targetType="USER" username={profile.username} accessibilityLabel={`Report ${name}`} fontSize={15} />
        </View>
      )}
      {profile.isSelf ? null : <BlockControl username={profile.username} name={name} />}
    </Screen>
  );
}

/** Block, with a confirmation step. After blocking, the profile closes because it no longer opens. */
function BlockControl({ username, name }: { readonly username: string; readonly name: string }) {
  const { colors, spacing } = useTheme();
  const [confirming, setConfirming] = useState(false);
  const blockMutation = useBlock(username);
  if (!confirming) {
    return (
      <Pressable accessibilityRole="button" accessibilityLabel={`Block ${name}`} onPress={() => setConfirming(true)} hitSlop={8}>
        <Text style={{ color: colors.danger, textAlign: 'center' }}>Block {name}</Text>
      </Pressable>
    );
  }
  return (
    <View style={{ gap: spacing.sm }}>
      <Text style={{ color: colors.text }}>
        Block {name}? You will stop following each other and won&apos;t see each other&apos;s profiles, posts or comments. They
        are not told. You can unblock them in Settings.
      </Text>
      <FormMessage message={blockMutation.isError ? submitMessage(blockMutation.error) : null} />
      <PrimaryButton
        label="Block"
        variant="danger"
        loading={blockMutation.isPending}
        onPress={() => blockMutation.mutate(true, { onSuccess: () => router.back() })}
      />
      <PrimaryButton label="Cancel" variant="secondary" onPress={() => setConfirming(false)} />
    </View>
  );
}

