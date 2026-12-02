import { router } from 'expo-router';
import { useEffect, useRef, useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';

import { PrimaryButton } from '@/components/PrimaryButton';
import { DEFAULT_MAP_CENTER } from '@/lib/config';
import { useTheme } from '@/theme';

import { GymRecordsSummary } from '../leaderboard/GymRecordsSummary';
import { useUnreadCount } from '../notifications/useNotifications';
import { useMyProfile } from '../profile/useMyProfile';

import { GymMap, type GymMapHandle } from './GymMap';
import { locateUser } from './location';
import type { MapBounds } from './mapArea';
import { useGymsInArea } from './useGyms';

/** Zoom that shows a city; used before the user's position is known. */
const CITY_ZOOM = 11;
/** Zoom that shows a neighbourhood; used once the user's position is known. */
const NEIGHBOURHOOD_ZOOM = 13;

type LocationState = 'checking' | 'granted' | 'denied';

/**
 * The home screen: a map of gyms around the user. Tapping a pin opens a panel with the gym and its
 * record holders; the search bar finds gyms by name, which is also the fallback when location is
 * off. "Log a lift" starts the core loop from anywhere, with the nearest gym picked.
 */
export function MapScreen() {
  const { colors, spacing, radius } = useTheme();
  const map = useRef<GymMapHandle>(null);
  const [bounds, setBounds] = useState<MapBounds | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [location, setLocation] = useState<LocationState>('checking');
  const area = useGymsInArea(bounds);
  const unit = useMyProfile().data?.unitPreference ?? 'KG';
  const unread = useUnreadCount().data ?? 0;
  const gyms = area.data?.gyms ?? [];
  const selected = gyms.find((gym) => gym.id === selectedId) ?? null;

  useEffect(() => {
    let cancelled = false;
    void locateUser(true).then((result) => {
      if (cancelled) {
        return;
      }
      setLocation(result.status);
      if (result.status === 'granted' && result.position) {
        map.current?.flyTo(result.position, NEIGHBOURHOOD_ZOOM);
      }
    });
    return () => {
      cancelled = true;
    };
  }, []);

  const suggestHere = () => {
    const center = map.current?.center() ?? DEFAULT_MAP_CENTER;
    router.push({
      pathname: '/gyms/suggest',
      params: { latitude: String(center.latitude), longitude: String(center.longitude) },
    });
  };

  const panel = { backgroundColor: colors.surface, borderColor: colors.border, borderRadius: radius.md };
  return (
    <View style={styles.fill}>
      <GymMap
        ref={map}
        initialCenter={DEFAULT_MAP_CENTER}
        initialZoom={CITY_ZOOM}
        gyms={gyms}
        showUserLocation={location === 'granted'}
        onAreaChange={setBounds}
        onGymPress={setSelectedId}
      />
      <SafeAreaView edges={['top']} style={[styles.top, { padding: spacing.md, gap: spacing.sm }]} pointerEvents="box-none">
        <View style={[styles.row, { gap: spacing.sm }]}>
          <Pressable
            accessibilityRole="search"
            accessibilityLabel="Search gyms"
            onPress={() => router.push('/gyms/search')}
            style={[styles.search, panel, { padding: spacing.md }]}
          >
            <Text style={{ color: colors.textMuted, fontSize: 16 }}>Search gyms by name or address</Text>
          </Pressable>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Feed"
            onPress={() => router.push('/feed')}
            style={[panel, styles.iconButton, { padding: spacing.md }]}
          >
            <Text style={{ color: colors.primary, fontSize: 16, fontWeight: '600' }}>Feed</Text>
          </Pressable>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={unread > 0 ? `Notifications, ${unread} new` : 'Notifications'}
            onPress={() => router.push('/notifications')}
            style={[panel, styles.iconButton, { padding: spacing.md }]}
          >
            <Text style={{ color: colors.primary, fontSize: 16, fontWeight: '600' }}>
              {unread > 0 ? `🔔 ${unread > 99 ? '99+' : unread}` : '🔔'}
            </Text>
          </Pressable>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Your profile"
            onPress={() => router.push('/profile')}
            style={[panel, styles.iconButton, { padding: spacing.md }]}
          >
            <Text style={{ color: colors.primary, fontSize: 16, fontWeight: '600' }}>Me</Text>
          </Pressable>
        </View>
        {location === 'denied' ? (
          <Banner tone="info">Location is off, so the map starts in the launch area. Search to find your gym.</Banner>
        ) : null}
        {area.isError ? (
          <Banner tone="error" action={{ label: 'Try again', onPress: () => void area.refetch() }}>
            Could not load gyms here.
          </Banner>
        ) : null}
        {area.data?.truncated ? <Banner tone="info">Zoom in to see every gym in this area.</Banner> : null}
        {area.isSuccess && !area.isPlaceholderData && gyms.length === 0 ? (
          <Banner tone="info" action={{ label: 'Suggest a gym', onPress: suggestHere }}>
            No gyms here yet.
          </Banner>
        ) : null}
        {area.isFetching ? <ActivityIndicator accessibilityLabel="Loading gyms" color={colors.primary} /> : null}
      </SafeAreaView>
      <SafeAreaView edges={['bottom']} style={[styles.bottom, { padding: spacing.md }]} pointerEvents="box-none">
        {selected ? (
          <View accessibilityLabel={`Selected gym ${selected.name}`} style={[panel, { padding: spacing.md, gap: spacing.sm }]}>
            <View style={[styles.row, styles.spread]}>
              <Text accessibilityRole="header" style={[styles.gymName, { color: colors.text }]} numberOfLines={2}>
                {selected.name}
              </Text>
              <Pressable accessibilityRole="button" accessibilityLabel="Close" onPress={() => setSelectedId(null)} hitSlop={12}>
                <Text style={{ color: colors.textMuted, fontSize: 18 }}>✕</Text>
              </Pressable>
            </View>
            {selected.address ? <Text style={{ color: colors.textMuted }}>{selected.address}</Text> : null}
            <GymRecordsSummary gymId={selected.id} unit={unit} />
            <View style={[styles.row, { gap: spacing.sm }]}>
              <View style={styles.grow}>
                <PrimaryButton label="Open gym" onPress={() => router.push({ pathname: '/gyms/[id]', params: { id: selected.id } })} />
              </View>
              <View style={styles.grow}>
                <PrimaryButton
                  label="Log a lift"
                  variant="secondary"
                  onPress={() => router.push({ pathname: '/lifts/new', params: { gymId: selected.id } })}
                />
              </View>
            </View>
          </View>
        ) : (
          <View style={[styles.row, styles.spread]}>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Missing a gym? Suggest one here"
              onPress={suggestHere}
              style={[panel, { paddingVertical: spacing.sm, paddingHorizontal: spacing.md }]}
            >
              <Text style={{ color: colors.primary, fontWeight: '600' }}>Missing a gym?</Text>
            </Pressable>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Log a lift at the nearest gym"
              onPress={() => router.push('/lifts/new')}
              style={[panel, { paddingVertical: spacing.sm, paddingHorizontal: spacing.md, backgroundColor: colors.primary, borderColor: colors.primary }]}
            >
              <Text style={{ color: colors.onPrimary, fontWeight: '700' }}>Log a lift</Text>
            </Pressable>
          </View>
        )}
      </SafeAreaView>
    </View>
  );
}

/** A short message over the map, with an optional action. */
function Banner({
  tone,
  children,
  action,
}: {
  readonly tone: 'info' | 'error';
  readonly children: string;
  readonly action?: { readonly label: string; readonly onPress: () => void };
}) {
  const { colors, spacing, radius } = useTheme();
  return (
    <View
      accessibilityRole={tone === 'error' ? 'alert' : undefined}
      style={[
        styles.row,
        styles.spread,
        {
          backgroundColor: colors.surface,
          borderColor: tone === 'error' ? colors.danger : colors.border,
          borderWidth: 1,
          borderRadius: radius.sm,
          padding: spacing.sm,
          gap: spacing.sm,
        },
      ]}
    >
      <Text style={[styles.shrink, { color: tone === 'error' ? colors.danger : colors.text }]}>{children}</Text>
      {action ? (
        <Pressable accessibilityRole="button" accessibilityLabel={action.label} onPress={action.onPress} hitSlop={8}>
          <Text style={{ color: colors.primary, fontWeight: '600' }}>{action.label}</Text>
        </Pressable>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  fill: { flex: 1 },
  top: { position: 'absolute', top: 0, left: 0, right: 0 },
  bottom: { position: 'absolute', bottom: 0, left: 0, right: 0 },
  row: { flexDirection: 'row', alignItems: 'center' },
  spread: { justifyContent: 'space-between' },
  search: { flex: 1, borderWidth: 1 },
  iconButton: { borderWidth: 1 },
  gymName: { fontSize: 20, fontWeight: '700', flexShrink: 1 },
  grow: { flex: 1 },
  shrink: { flexShrink: 1 },
});
