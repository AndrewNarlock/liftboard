import { router } from 'expo-router';
import { ActivityIndicator, StyleSheet, Text } from 'react-native';

import { FormMessage } from '@/components/FormMessage';
import { MenuButton, type MenuItem } from '@/components/MenuButton';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { GymBoard } from '../leaderboard/GymBoard';
import { useMyProfile } from '../profile/useMyProfile';

import { useGym } from './useGyms';

/** Props for {@link GymDetailScreen}. */
export interface GymDetailScreenProps {
  /** The gym's id, from the route. */
  readonly id: string;
}

/**
 * One gym: its leaderboard, with the "Beat this" card and a button to log a lift there. Posting
 * about the gym and reporting a problem with it are in the More menu.
 */
export function GymDetailScreen({ id }: GymDetailScreenProps) {
  const { colors } = useTheme();
  const { data: gym, error, isPending, refetch, isRefetching } = useGym(id);
  const unit = useMyProfile().data?.unitPreference ?? 'KG';

  if (isPending) {
    return (
      <Screen edges={['left', 'right', 'bottom']}>
        <ActivityIndicator accessibilityLabel="Loading gym" color={colors.text} />
      </Screen>
    );
  }
  if (error || !gym) {
    return (
      <Screen title="Gym" edges={['left', 'right', 'bottom']}>
        <FormMessage message={error?.status === 404 ? 'This gym does not exist.' : submitMessage(error)} />
        {error?.status === 404 ? null : (
          <PrimaryButton label="Try again" onPress={() => void refetch()} loading={isRefetching} />
        )}
      </Screen>
    );
  }

  const closed = gym.status === 'CLOSED';
  const menu: MenuItem[] = [
    { label: 'Report a problem', onPress: () => router.push({ pathname: '/gyms/[id]/report', params: { id: gym.id } }) },
  ];
  if (!closed) {
    menu.unshift({ label: 'Post about this gym', onPress: () => router.push({ pathname: '/posts/new', params: { gymId: gym.id } }) });
  }

  return (
    <Screen title={gym.name} subtitle={gym.address ?? undefined} actions={<MenuButton items={menu} />} edges={['left', 'right', 'bottom']}>
      {closed ? <FormMessage tone="info" message="This gym is marked as closed and is hidden from the map." /> : null}
      <GymBoard
        gymId={gym.id}
        unit={unit}
        onLogLift={
          closed
            ? undefined
            : (board) =>
                router.push({
                  pathname: '/lifts/new',
                  params: board === 'TOTAL' ? { gymId: gym.id } : { gymId: gym.id, liftType: board },
                })
        }
      />
      {gym.source === 'OSM' ? <Text style={[styles.credit, { color: colors.textMuted }]}>Gym data © OpenStreetMap contributors</Text> : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  credit: { fontSize: 12 },
});
