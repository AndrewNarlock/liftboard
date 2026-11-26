import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import type { GymSummary } from '@/api/schema';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { useMyProfile } from '@/features/profile/useMyProfile';
import { submitMessage } from '@/lib/forms';
import { formatDistance } from '@/lib/units';
import { useTheme } from '@/theme';

import type { LatLng } from './gymsApi';
import { locateUser } from './location';
import { useDebouncedValue } from './useDebouncedValue';
import { useGymSearch } from './useGyms';

/** How long search waits after the last keystroke. */
const DEBOUNCE_MS = 300;

/**
 * Finds gyms by name or address. Nearer gyms rank first when the user has already allowed location;
 * this screen never asks for permission itself.
 */
export function GymSearchScreen() {
  const { colors, spacing } = useTheme();
  const [text, setText] = useState('');
  const [near, setNear] = useState<LatLng | null>(null);
  const query = useDebouncedValue(text, DEBOUNCE_MS);
  const search = useGymSearch(query, near);
  const unit = useMyProfile().data?.unitPreference ?? 'KG';

  useEffect(() => {
    let cancelled = false;
    void locateUser(false).then((result) => {
      if (!cancelled && result.status === 'granted') {
        setNear(result.position);
      }
    });
    return () => {
      cancelled = true;
    };
  }, []);

  const ready = query.trim().length >= 2;
  const results = search.data?.gyms ?? [];
  return (
    <Screen>
      <TextField
        label="Gym name or address"
        value={text}
        onChangeText={setText}
        autoFocus
        autoCorrect={false}
        returnKeyType="search"
        maxLength={100}
        hint={ready ? undefined : 'Type at least 2 letters.'}
      />
      {ready && search.isPending ? <ActivityIndicator accessibilityLabel="Searching" color={colors.primary} /> : null}
      {ready && search.isError ? (
        <View style={{ gap: spacing.sm }}>
          <FormMessage message={submitMessage(search.error)} />
          <PrimaryButton label="Try again" variant="secondary" onPress={() => void search.refetch()} />
        </View>
      ) : null}
      {ready && search.isSuccess && results.length === 0 ? (
        <View style={{ gap: spacing.sm }}>
          <Text style={{ color: colors.text, fontSize: 16 }}>No gyms match “{query.trim()}”.</Text>
          <Text style={{ color: colors.textMuted }}>
            If it is missing, go back to the map, move it to the gym, and tap “Missing a gym?”.
          </Text>
        </View>
      ) : null}
      {results.map((gym) => (
        <SearchResult key={gym.id} gym={gym} unit={unit} />
      ))}
    </Screen>
  );
}

/** One search result row. */
function SearchResult({ gym, unit }: { readonly gym: GymSummary; readonly unit: 'KG' | 'LB' }) {
  const { colors, spacing, radius } = useTheme();
  const distance = gym.distanceMeters != null ? formatDistance(gym.distanceMeters, unit) : null;
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={[gym.name, gym.address, distance ? `${distance} away` : null].filter(Boolean).join(', ')}
      onPress={() => router.push({ pathname: '/gyms/[id]', params: { id: gym.id } })}
      style={({ pressed }) => [
        styles.row,
        {
          backgroundColor: colors.surface,
          borderColor: colors.border,
          borderRadius: radius.md,
          padding: spacing.md,
          gap: spacing.sm,
          opacity: pressed ? 0.8 : 1,
        },
      ]}
    >
      <View style={styles.text}>
        <Text style={[styles.name, { color: colors.text }]}>{gym.name}</Text>
        {gym.address ? <Text style={{ color: colors.textMuted }}>{gym.address}</Text> : null}
      </View>
      {distance ? <Text style={{ color: colors.textMuted }}>{distance}</Text> : null}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', borderWidth: 1 },
  text: { flex: 1, gap: 2 },
  name: { fontSize: 16, fontWeight: '600' },
});
