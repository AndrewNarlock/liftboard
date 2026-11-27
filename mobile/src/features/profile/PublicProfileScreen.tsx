import { useQuery } from '@tanstack/react-query';
import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';

import type { ApiFailure } from '@/api/errors';
import type { PublicProfile } from '@/api/schema';
import { Avatar } from '@/components/Avatar';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { DIVISION_LABELS } from '@/lib/divisions';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { LifterStatsView } from '../leaderboard/LifterStatsView';
import { LiftHistory } from '../lifts/LiftHistory';

import { getProfile } from './profileApi';
import { useMyProfile } from './useMyProfile';

/** Props for {@link PublicProfileScreen}. */
export interface PublicProfileScreenProps {
  readonly username: string;
}

/**
 * Another lifter's profile, as opened from a leaderboard: name, picture, bio, division, lift stats
 * and recent lifts. A followers-only profile shows only the name and picture.
 */
export function PublicProfileScreen({ username }: PublicProfileScreenProps) {
  const { colors, spacing } = useTheme();
  const me = useMyProfile();
  const unit = me.data?.unitPreference ?? 'KG';
  const { data: profile, error, isPending, refetch, isRefetching } = useQuery<PublicProfile, ApiFailure>({
    queryKey: ['profile', 'user', username],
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
        <FormMessage message={error?.status === 404 ? 'This lifter does not exist.' : submitMessage(error)} />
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
        {profile.division ? <Text style={{ color: colors.textMuted }}>{DIVISION_LABELS[profile.division]} division</Text> : null}
        {profile.bio ? <Text style={[styles.bio, { color: colors.text }]}>{profile.bio}</Text> : null}
      </View>
      {profile.isPrivate ? (
        <FormMessage tone="info" message="This profile is private. Only followers can see this lifter's lifts." />
      ) : (
        <>
          <LifterStatsView username={profile.username} unit={unit} />
          <LiftHistory username={profile.username} unit={unit} canDelete={profile.isSelf} />
        </>
      )}
    </Screen>
  );
}

const styles = StyleSheet.create({
  header: { alignItems: 'center', marginTop: 16 },
  name: { fontSize: 24, fontWeight: '700' },
  bio: { fontSize: 16, textAlign: 'center' },
});
