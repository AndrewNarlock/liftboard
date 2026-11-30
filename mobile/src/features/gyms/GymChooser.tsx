import { useQuery } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import type { ApiFailure } from '@/api/errors';
import type { GymList, GymSummary } from '@/api/schema';
import { TextField } from '@/components/TextField';
import { formatDistance, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { getNearbyGyms, type LatLng } from './gymsApi';
import { locateUser } from './location';
import { useDebouncedValue } from './useDebouncedValue';
import { useGym, useGymSearch } from './useGyms';

/** How far to look for the nearest gym. */
const NEARBY_RADIUS_KM = 5;

/** A gym the user picked, or that was picked for them. */
export interface ChosenGym {
  readonly id: string;
  readonly name: string;
  readonly address?: string | null;
}

/** The state behind a {@link GymChooser}, from {@link useGymChoice}. */
export interface GymChoice {
  /** The gym in use: the one the user picked, else the route's gym, else the nearest one. */
  readonly gym: ChosenGym | null;
  /** Whether `gym` is the nearest gym, picked for the user. */
  readonly isNearestPick: boolean;
  /** The phone's rough position, if the user already allowed location; never stored by the server. */
  readonly position: LatLng | null;
  /** Gyms near the phone, nearest first. */
  readonly nearby: readonly GymSummary[];
  /** Whether the route's gym is still loading. */
  readonly loadingRouteGym: boolean;
  /** Replaces the gym with one the user picked. */
  readonly choose: (gym: ChosenGym) => void;
}

/**
 * Settles which gym a lift or post is at: a gym the user picks wins, then the gym from the route,
 * then the nearest gym. Only uses a location permission the user already gave (on the map); it
 * never asks again here.
 *
 * @param gymId a gym from the route, if any
 */
export function useGymChoice(gymId?: string): GymChoice {
  const [position, setPosition] = useState<LatLng | null>(null);
  const [chosen, setChosen] = useState<ChosenGym | null>(null);
  const routeGym = useGym(gymId);
  const nearby = useQuery<GymList, ApiFailure>({
    queryKey: ['gyms', 'nearby', position?.latitude, position?.longitude],
    queryFn: () => getNearbyGyms(position as LatLng, NEARBY_RADIUS_KM),
    enabled: position !== null,
  });

  useEffect(() => {
    let cancelled = false;
    void locateUser(false).then((located) => {
      if (!cancelled && located.status === 'granted' && located.position) {
        setPosition(located.position);
      }
    });
    return () => {
      cancelled = true;
    };
  }, []);

  const nearest = nearby.data?.gyms[0];
  const gym: ChosenGym | null =
    chosen ??
    (routeGym.data ? { id: routeGym.data.id, name: routeGym.data.name, address: routeGym.data.address } : null) ??
    (!gymId && nearest ? { id: nearest.id, name: nearest.name, address: nearest.address } : null);
  return {
    gym,
    isNearestPick: !chosen && !gymId && gym !== null,
    position,
    nearby: nearby.data?.gyms ?? [],
    loadingRouteGym: Boolean(gymId) && routeGym.isPending,
    choose: setChosen,
  };
}

/** Props for {@link GymChooser}. */
export interface GymChooserProps {
  /** The state, from {@link useGymChoice}. */
  readonly choice: GymChoice;
  /** The unit for distances. */
  readonly unit: WeightUnit;
  /** The label above the gym. */
  readonly label?: string;
  /** A problem to show under it. */
  readonly error?: string;
  /** Called after the user picks a gym. */
  readonly onChosen?: () => void;
}

/** Shows the chosen gym with a "Change" link, or a search and the nearby gyms to pick from. */
export function GymChooser({ choice, unit, label = 'Gym', error, onChosen }: GymChooserProps) {
  const { colors, spacing } = useTheme();
  const [picking, setPicking] = useState(false);
  const { gym } = choice;
  return (
    <View style={{ gap: spacing.xs }}>
      <Text style={[styles.label, { color: colors.text }]}>{label}</Text>
      {gym && !picking ? (
        <View accessibilityLabel={`Gym ${gym.name}`} style={[styles.row, { gap: spacing.sm }]}>
          <View style={styles.shrink}>
            <Text style={{ color: colors.text, fontSize: 16, fontWeight: '600' }}>{gym.name}</Text>
            {choice.isNearestPick ? <Text style={{ color: colors.textMuted, fontSize: 13 }}>Nearest gym to you</Text> : null}
          </View>
          <Pressable accessibilityRole="button" accessibilityLabel="Change gym" onPress={() => setPicking(true)} hitSlop={8}>
            <Text style={{ color: colors.primary, fontWeight: '600' }}>Change</Text>
          </Pressable>
        </View>
      ) : null}
      {choice.loadingRouteGym ? <ActivityIndicator accessibilityLabel="Loading gym" color={colors.primary} /> : null}
      {!gym || picking ? (
        <GymPicker
          near={choice.position}
          nearby={choice.nearby}
          unit={unit}
          onPick={(picked) => {
            choice.choose(picked);
            setPicking(false);
            onChosen?.();
          }}
        />
      ) : null}
      {error ? <Text style={{ color: colors.danger, fontSize: 13 }}>{error}</Text> : null}
    </View>
  );
}

/** Search and nearby gyms, to choose from. */
function GymPicker({
  near,
  nearby,
  unit,
  onPick,
}: {
  readonly near: LatLng | null;
  readonly nearby: readonly GymSummary[];
  readonly unit: WeightUnit;
  readonly onPick: (gym: ChosenGym) => void;
}) {
  const { colors, spacing, radius } = useTheme();
  const [text, setText] = useState('');
  const debounced = useDebouncedValue(text, 300);
  const search = useGymSearch(debounced, near);
  const gyms = text.trim().length >= 2 ? (search.data?.gyms ?? []) : nearby;
  return (
    <View style={{ gap: spacing.sm }}>
      <TextField label="Find your gym" value={text} onChangeText={setText} autoCorrect={false} placeholder="Name or address" />
      {search.isFetching ? <ActivityIndicator accessibilityLabel="Searching gyms" color={colors.primary} /> : null}
      {gyms.map((g) => (
        <Pressable
          key={g.id}
          accessibilityRole="button"
          accessibilityLabel={`Choose ${g.name}`}
          onPress={() => onPick({ id: g.id, name: g.name, address: g.address })}
          style={[styles.option, { borderColor: colors.border, borderRadius: radius.sm, padding: spacing.sm, backgroundColor: colors.surface }]}
        >
          <Text style={{ color: colors.text, fontWeight: '600' }}>{g.name}</Text>
          <Text style={{ color: colors.textMuted, fontSize: 13 }}>
            {[g.address, g.distanceMeters != null ? formatDistance(g.distanceMeters, unit) : null].filter(Boolean).join(' · ')}
          </Text>
        </Pressable>
      ))}
      {text.trim().length < 2 && nearby.length === 0 ? (
        <Text style={{ color: colors.textMuted, fontSize: 13 }}>Type at least 2 letters to search.</Text>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  label: { fontSize: 15, fontWeight: '600' },
  row: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
  shrink: { flexShrink: 1 },
  option: { borderWidth: 1 },
});
