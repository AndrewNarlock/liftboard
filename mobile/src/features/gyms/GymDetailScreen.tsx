import { router } from 'expo-router';
import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';

import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { GymBoard } from '../leaderboard/GymBoard';
import { GymRecordsSummary } from '../leaderboard/GymRecordsSummary';
import { useMyProfile } from '../profile/useMyProfile';

import { useGym } from './useGyms';

/** Props for {@link GymDetailScreen}. */
export interface GymDetailScreenProps {
  /** The gym's id, from the route. */
  readonly id: string;
}

/** One gym: its record holders, its leaderboard, and a button to log a lift there. */
export function GymDetailScreen({ id }: GymDetailScreenProps) {
  const { colors, spacing, radius } = useTheme();
  const { data: gym, error, isPending, refetch, isRefetching } = useGym(id);
  const unit = useMyProfile().data?.unitPreference ?? 'KG';

  if (isPending) {
    return (
      <Screen>
        <ActivityIndicator accessibilityLabel="Loading gym" color={colors.primary} />
      </Screen>
    );
  }
  if (error || !gym) {
    return (
      <Screen title="Gym">
        <FormMessage message={error?.status === 404 ? 'This gym does not exist.' : submitMessage(error)} />
        {error?.status === 404 ? null : (
          <PrimaryButton label="Try again" onPress={() => void refetch()} loading={isRefetching} />
        )}
      </Screen>
    );
  }

  return (
    <Screen title={gym.name} subtitle={gym.address ?? undefined}>
      {gym.status === 'CLOSED' ? (
        <FormMessage tone="info" message="This gym is marked as closed and is hidden from the map." />
      ) : (
        <>
          <PrimaryButton label="Log a lift here" onPress={() => router.push({ pathname: '/lifts/new', params: { gymId: gym.id } })} />
          <PrimaryButton
            label="Post about this gym"
            variant="secondary"
            onPress={() => router.push({ pathname: '/posts/new', params: { gymId: gym.id } })}
          />
        </>
      )}
      <View
        style={[styles.card, { backgroundColor: colors.surface, borderColor: colors.border, borderRadius: radius.md, padding: spacing.md, gap: spacing.sm }]}
      >
        <Text accessibilityRole="header" style={[styles.cardTitle, { color: colors.text }]}>
          Record holders
        </Text>
        <GymRecordsSummary gymId={gym.id} unit={unit} />
      </View>
      <GymBoard gymId={gym.id} unit={unit} />
      <PrimaryButton
        label="Report a problem"
        variant="secondary"
        onPress={() => router.push({ pathname: '/gyms/[id]/report', params: { id: gym.id } })}
      />
      {gym.source === 'OSM' ? (
        <Text style={{ color: colors.textMuted, fontSize: 12 }}>Gym data © OpenStreetMap contributors</Text>
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  card: { borderWidth: 1 },
  cardTitle: { fontSize: 18, fontWeight: '600' },
});
