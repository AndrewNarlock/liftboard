import { useMutation, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import { Avatar } from '@/components/Avatar';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { DIVISION_LABELS } from '@/lib/divisions';
import { submitMessage } from '@/lib/forms';
import { formatWeight } from '@/lib/units';
import { useTheme } from '@/theme';

import { UserPosts } from '../feed/UserPosts';
import { LifterStatsView } from '../leaderboard/LifterStatsView';
import { LiftHistory } from '../lifts/LiftHistory';
import { FollowCounts } from '../social/FollowCounts';

import { pickAvatarPhoto, uploadAvatar } from './avatarUpload';
import { myProfileQueryKey, useMyProfile } from './useMyProfile';

/**
 * The signed-in user's profile: picture, name, bio, follow counts and requests, division, latest
 * body weight, lift stats, recent lifts and posts.
 */
export function ProfileScreen() {
  const { colors, spacing } = useTheme();
  const queryClient = useQueryClient();
  const { data: profile, error, isPending, refetch, isRefetching } = useMyProfile();
  const [notice, setNotice] = useState<string | null>(null);

  const changeAvatar = useMutation({
    mutationFn: async () => {
      setNotice(null);
      const picked = await pickAvatarPhoto();
      if (picked === 'cancelled') {
        return null;
      }
      if (picked === 'permissionDenied') {
        setNotice('Allow photo access in Settings to choose a profile picture.');
        return null;
      }
      return uploadAvatar(picked);
    },
    onSuccess: (updated) => {
      if (updated) {
        queryClient.setQueryData(myProfileQueryKey, updated);
      }
    },
  });

  if (isPending) {
    return (
      <Screen>
        <ActivityIndicator accessibilityLabel="Loading your profile" color={colors.primary} />
      </Screen>
    );
  }
  if (error || !profile) {
    return (
      <Screen title="Your profile">
        <FormMessage message={submitMessage(error)} />
        <PrimaryButton label="Try again" onPress={() => void refetch()} loading={isRefetching} />
      </Screen>
    );
  }

  const name = profile.displayName ?? profile.username;
  return (
    <Screen>
      <View style={[styles.header, { gap: spacing.sm }]}>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Change profile picture"
          onPress={() => changeAvatar.mutate()}
          disabled={changeAvatar.isPending}
        >
          <Avatar url={profile.avatarUrl} name={name} size={112} />
          {changeAvatar.isPending ? <ActivityIndicator style={StyleSheet.absoluteFill} color={colors.primary} /> : null}
        </Pressable>
        <Text accessibilityRole="header" style={[styles.name, { color: colors.text }]}>
          {name}
        </Text>
        <Text style={{ color: colors.textMuted, fontSize: 16 }}>@{profile.username}</Text>
        {profile.bio ? <Text style={[styles.bio, { color: colors.text }]}>{profile.bio}</Text> : null}
      </View>
      <FollowCounts
        username={profile.username}
        followers={profile.followersCount}
        following={profile.followingCount}
        friends={profile.friendsCount}
        canOpen
        isSelf
      />
      {profile.pendingFollowRequests > 0 ? (
        <PrimaryButton
          label={`Follow requests (${profile.pendingFollowRequests})`}
          onPress={() => router.push({ pathname: '/people/[kind]', params: { kind: 'requests' } })}
        />
      ) : null}
      <PrimaryButton label="Find lifters" variant="secondary" onPress={() => router.push('/people/search')} />
      <FormMessage message={changeAvatar.isError ? submitMessage(changeAvatar.error) : null} />
      <FormMessage tone="info" message={notice} />
      <View style={[styles.facts, { borderColor: colors.border, padding: spacing.md, gap: spacing.sm }]}>
        <Fact label="Division" value={DIVISION_LABELS[profile.division]} />
        <Fact
          label="Body weight"
          value={profile.bodyWeightKg != null ? formatWeight(profile.bodyWeightKg, profile.unitPreference) : 'Not set'}
        />
        <Fact label="Profile" value={profile.profileVisibility === 'PUBLIC' ? 'Public' : 'Followers only'} />
      </View>
      <Text style={{ color: colors.textMuted, fontSize: 13 }}>
        Only you can see your body weight, height and date of birth.
      </Text>
      <PrimaryButton label="Log a lift" onPress={() => router.push('/lifts/new')} />
      <LifterStatsView username={profile.username} unit={profile.unitPreference} />
      <LiftHistory username={profile.username} unit={profile.unitPreference} canDelete />
      <UserPosts username={profile.username} unit={profile.unitPreference} />
      <View style={{ gap: spacing.md }}>
        <PrimaryButton label="Edit profile" variant="secondary" onPress={() => router.push('/edit-profile')} />
        <PrimaryButton label="Settings" variant="secondary" onPress={() => router.push('/settings')} />
      </View>
    </Screen>
  );
}

function Fact({ label, value }: { readonly label: string; readonly value: string }) {
  const { colors } = useTheme();
  return (
    <View style={styles.fact}>
      <Text style={{ color: colors.textMuted, fontSize: 15 }}>{label}</Text>
      <Text style={{ color: colors.text, fontSize: 15, fontWeight: '600' }}>{value}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  header: { alignItems: 'center', marginTop: 16 },
  name: { fontSize: 24, fontWeight: '700' },
  bio: { fontSize: 16, textAlign: 'center' },
  facts: { borderWidth: 1, borderRadius: 12 },
  fact: { flexDirection: 'row', justifyContent: 'space-between' },
});
