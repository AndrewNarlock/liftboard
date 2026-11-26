import { router } from 'expo-router';
import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';

import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { useGym } from './useGyms';

/** Props for {@link GymDetailScreen}. */
export interface GymDetailScreenProps {
  /** The gym's id, from the route. */
  readonly id: string;
}

/** One gym. Its record boards arrive with lift logging (Phase 3). */
export function GymDetailScreen({ id }: GymDetailScreenProps) {
  const { colors, spacing, radius } = useTheme();
  const { data: gym, error, isPending, refetch, isRefetching } = useGym(id);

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
      ) : null}
      <View
        style={[styles.card, { backgroundColor: colors.surface, borderColor: colors.border, borderRadius: radius.md, padding: spacing.md, gap: spacing.xs }]}
      >
        <Text style={[styles.cardTitle, { color: colors.text }]}>Record boards</Text>
        <Text style={{ color: colors.textMuted }}>
          Squat, bench, deadlift and overhead press boards for this gym arrive with lift logging.
        </Text>
      </View>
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
