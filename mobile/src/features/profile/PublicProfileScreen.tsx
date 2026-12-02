import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import type { ApiFailure } from '@/api/errors';
import type { PublicProfile } from '@/api/schema';
import { Avatar } from '@/components/Avatar';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { DIVISION_LABELS } from '@/lib/divisions';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { UserPosts } from '../feed/UserPosts';
import { LifterStatsView } from '../leaderboard/LifterStatsView';
import { LiftHistory } from '../lifts/LiftHistory';
import { FollowButton } from '../social/FollowButton';
import { FollowCounts } from '../social/FollowCounts';
import { ReportLink } from '../safety/ReportLink';
import { profileKey, useBlock } from '../social/useSocial';

import { getProfile } from './profileApi';
import { useMyProfile } from './useMyProfile';

/** Props for {@link PublicProfileScreen}. */
export interface PublicProfileScreenProps {
  readonly username: string;
}

/**
 * Another lifter's profile: name, picture, bio, division, follow counts and the Follow button, then
 * their stats, lifts and posts. A followers-only profile shows only the name, picture and counts
 * until you follow it. You can block the lifter from here; they are not told.
 */
export function PublicProfileScreen({ username }: PublicProfileScreenProps) {
  const { colors, spacing } = useTheme();
  const me = useMyProfile();
  const unit = me.data?.unitPreference ?? 'KG';
  const { data: profile, error, isPending, refetch, isRefetching } = useQuery<PublicProfile, ApiFailure>({
    queryKey: profileKey(username),
    queryFn: () => getProfile(username),
  });

  if (isPending) {
    return (
      <Screen>
        <ActivityIndicator accessibilityLabel="Loading profile" color={colors.primary} />
      </Screen>
    );
  }
  if (error || !profile) {
    return (
      <Screen title="Lifter">
        <FormMessage message={error?.status === 404 ? 'This lifter is not available.' : submitMessage(error)} />
        {error?.status === 404 ? null : <PrimaryButton label="Try again" onPress={() => void refetch()} loading={isRefetching} />}
      </Screen>
    );
  }

  const name = profile.displayName ?? profile.username;
  return (
    <Screen>
      <View style={[styles.header, { gap: spacing.sm }]}>
        <Avatar url={profile.avatarUrl} name={name} size={96} />
        <Text accessibilityRole="header" style={[styles.name, { color: colors.text }]}>
          {name}
        </Text>
        <Text style={{ color: colors.textMuted, fontSize: 16 }}>@{profile.username}</Text>
        {profile.relationship.followedBy === 'ACCEPTED' && !profile.relationship.friends ? (
          <Text style={{ color: colors.textMuted }}>Follows you</Text>
        ) : null}
        {profile.division ? <Text style={{ color: colors.textMuted }}>{DIVISION_LABELS[profile.division]} division</Text> : null}
        {profile.bio ? <Text style={[styles.bio, { color: colors.text }]}>{profile.bio}</Text> : null}
      </View>
      <FollowCounts
        username={profile.username}
        followers={profile.followersCount}
        following={profile.followingCount}
        friends={profile.friendsCount}
        canOpen={!profile.isPrivate}
        isSelf={profile.isSelf}
      />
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

const styles = StyleSheet.create({
  header: { alignItems: 'center', marginTop: 16 },
  name: { fontSize: 24, fontWeight: '700' },
  bio: { fontSize: 16, textAlign: 'center' },
});
