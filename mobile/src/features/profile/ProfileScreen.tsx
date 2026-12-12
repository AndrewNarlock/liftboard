import { router } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';

import { ChoiceGroup } from '@/components/ChoiceGroup';
import { FormMessage } from '@/components/FormMessage';
import { IconButton } from '@/components/IconButton';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { DIVISION_LABELS } from '@/lib/divisions';
import { submitMessage } from '@/lib/forms';
import { formatWeight } from '@/lib/units';
import { useTheme } from '@/theme';

import { UserPosts } from '../feed/UserPosts';
import { LifterStatsView } from '../leaderboard/LifterStatsView';
import { LiftHistory } from '../lifts/LiftHistory';
import { ShowcaseRow } from '../progress/ShowcaseRow';
import { useAchievements } from '../progress/useProgress';
import { FollowCounts } from '../social/FollowCounts';

import { ProfileHeader } from './ProfileHeader';
import { useMyProfile } from './useMyProfile';

type Section = 'LIFTS' | 'POSTS';

/**
 * The signed-in user's profile: picture (always the default one while profile pictures are off;
 * docs/PLAN.md section 16), name, level, bio and division, follow counts, the Tracker button that
 * opens your private workout tracker (section 19; only here, never on someone else's profile), then
 * the badges picked for show and a link to every badge (section 18), follow requests, a tile per lift, gym
 * records, then recent lifts or posts. Finding lifters, editing the profile and settings sit at the
 * top right.
 */
export function ProfileScreen() {
  const { colors } = useTheme();
  const { data: profile, error, isPending, refetch, isRefetching } = useMyProfile();
  const [section, setSection] = useState<Section>('LIFTS');
  const progress = useAchievements(profile?.username);

  if (isPending) {
    return (
      <Screen edges={['top', 'left', 'right']}>
        <ActivityIndicator accessibilityLabel="Loading your profile" color={colors.text} />
      </Screen>
    );
  }
  if (error || !profile) {
    return (
      <Screen title="Your profile" edges={['top', 'left', 'right']}>
        <FormMessage message={submitMessage(error)} />
        <PrimaryButton label="Try again" onPress={() => void refetch()} loading={isRefetching} />
      </Screen>
    );
  }

  const name = profile.displayName ?? profile.username;
  return (
    <Screen
      edges={['top', 'left', 'right']}
      actions={
        <>
          <IconButton icon="user-plus" label="Find lifters" onPress={() => router.push('/people/search')} />
          <IconButton icon="edit" label="Edit profile" onPress={() => router.push('/edit-profile')} />
          <IconButton icon="settings" label="Settings" onPress={() => router.push('/settings')} />
        </>
      }
    >
      <ProfileHeader
        name={name}
        username={profile.username}
        avatarUrl={profile.avatarUrl}
        bio={profile.bio}
        level={progress.data?.level.level}
        chips={[DIVISION_LABELS[profile.division], profile.profileVisibility === 'PUBLIC' ? 'Public profile' : 'Followers only']}
      />
      <FollowCounts
        username={profile.username}
        followers={profile.followersCount}
        following={profile.followingCount}
        friends={profile.friendsCount}
        canOpen
        isSelf
      />
      <PrimaryButton label="Tracker" icon="calendar" variant="secondary" onPress={() => router.navigate('/routines')} />
      <ShowcaseRow
        showcase={progress.data?.showcase ?? []}
        username={profile.username}
        isSelf
        earnedCount={progress.data?.earnedCount ?? 0}
      />
      {profile.pendingFollowRequests > 0 ? (
        <PrimaryButton
          label={`Follow requests (${profile.pendingFollowRequests})`}
          size="sm"
          onPress={() => router.push({ pathname: '/people/[kind]', params: { kind: 'requests' } })}
        />
      ) : null}
      <LifterStatsView username={profile.username} unit={profile.unitPreference} onLogLift={() => router.push('/lifts/new')} />
      <View style={[styles.private, { backgroundColor: colors.fill }]}>
        <View style={styles.fact}>
          <Text style={[styles.factLabel, { color: colors.text }]}>Body weight</Text>
          <Text style={[styles.factValue, { color: colors.text }]}>
            {profile.bodyWeightKg != null ? formatWeight(profile.bodyWeightKg, profile.unitPreference) : 'Not set'}
          </Text>
        </View>
        <Text style={[styles.note, { color: colors.textMuted }]}>Only you can see your body weight, height and date of birth.</Text>
      </View>
      <ChoiceGroup<Section>
        label="Show"
        hideLabel
        choices={[
          { value: 'LIFTS', label: 'Lifts' },
          { value: 'POSTS', label: 'Posts' },
        ]}
        value={section}
        onChange={setSection}
      />
      {section === 'LIFTS' ? (
        <LiftHistory username={profile.username} unit={profile.unitPreference} canDelete />
      ) : (
        <UserPosts username={profile.username} unit={profile.unitPreference} />
      )}
    </Screen>
  );
}

const styles = StyleSheet.create({
  private: { borderRadius: 18, padding: 14, gap: 6 },
  fact: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'baseline' },
  factLabel: { fontSize: 15 },
  factValue: { fontSize: 15, fontWeight: '700' },
  note: { fontSize: 13, lineHeight: 18 },
});
