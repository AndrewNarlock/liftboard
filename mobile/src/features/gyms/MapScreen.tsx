import { router } from 'expo-router';
import { useEffect, useMemo, useRef, useState } from 'react';
import { AccessibilityInfo, ActivityIndicator, Animated, PanResponder, Pressable, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';

import type { GymSummary } from '@/api/schema';
import { Icon } from '@/components/Icon';
import { IconButton } from '@/components/IconButton';
import { PrimaryButton } from '@/components/PrimaryButton';
import { DEFAULT_MAP_CENTER } from '@/lib/config';
import type { WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { GymRecordsSummary } from '../leaderboard/GymRecordsSummary';
import { useMyProfile } from '../profile/useMyProfile';

import { GymMap, type GymMapHandle } from './GymMap';
import { locateUser, type LocationResult } from './location';
import type { MapBounds } from './mapArea';
import { useGymsInArea } from './useGyms';

/** Zoom that shows a city; used before the user's position is known. */
const CITY_ZOOM = 11;
/** Zoom that shows a neighbourhood; used once the user's position is known. */
const NEIGHBOURHOOD_ZOOM = 13;
/** How far the gym panel must be dragged down, in points, to close it. */
const CLOSE_DISTANCE = 80;

type LocationState = 'checking' | 'granted' | 'denied';

/**
 * The home screen: a map of gyms around the user. Tapping a pin raises a panel with the gym and its
 * record holders, which leads to the gym's board or to logging a lift there. The search bar finds
 * gyms by name, which is also the fallback when location is off.
 */
export function MapScreen() {
  const { colors } = useTheme();
  const map = useRef<GymMapHandle>(null);
  const [bounds, setBounds] = useState<MapBounds | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [location, setLocation] = useState<LocationState>('checking');
  const area = useGymsInArea(bounds);
  const profile = useMyProfile().data;
  const unit = profile?.unitPreference ?? 'KG';
  const gyms = area.data?.gyms ?? [];
  const selected = gyms.find((gym) => gym.id === selectedId) ?? null;

  useEffect(() => {
    let cancelled = false;
    void locateUser(true).then((result) => {
      if (!cancelled) {
        setLocation(showLocation(result, map.current));
      }
    });
    return () => {
      cancelled = true;
    };
  }, []);

  const recenter = async () => {
    setLocation(showLocation(await locateUser(true), map.current));
  };

  const suggestHere = () => {
    const center = map.current?.center() ?? DEFAULT_MAP_CENTER;
    router.push({
      pathname: '/gyms/suggest',
      params: { latitude: String(center.latitude), longitude: String(center.longitude) },
    });
  };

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
        selectedGymId={selectedId}
      />
      <SafeAreaView edges={['top']} style={styles.top} pointerEvents="box-none">
        <Pressable
          accessibilityRole="search"
          accessibilityLabel="Find a gym"
          onPress={() => router.push('/gyms/search')}
          style={({ pressed }) => [
            styles.search,
            { backgroundColor: colors.surface, shadowColor: colors.shadow, opacity: pressed ? 0.85 : 1 },
          ]}
        >
          <Icon name="search" color={colors.textMuted} size={20} />
          <Text style={[styles.searchText, { color: colors.textMuted }]}>Find a gym</Text>
        </Pressable>
        {location === 'denied' ? <Banner>Location is off, so the map starts in the launch area. Search to find your gym.</Banner> : null}
        {area.isError ? (
          <Banner tone="error" action={{ label: 'Try again', onPress: () => void area.refetch() }}>
            Could not load gyms here.
          </Banner>
        ) : null}
        {area.data?.truncated ? <Banner>Zoom in to see every gym in this area.</Banner> : null}
        {area.isSuccess && !area.isPlaceholderData && gyms.length === 0 ? (
          <Banner action={{ label: 'Suggest a gym', onPress: suggestHere }}>No gyms here yet.</Banner>
        ) : null}
        {area.isFetching ? <ActivityIndicator accessibilityLabel="Loading gyms" color={colors.text} /> : null}
      </SafeAreaView>
      <View style={styles.bottom} pointerEvents="box-none">
        <View style={styles.floatingRow} pointerEvents="box-none">
          {selected ? (
            <View />
          ) : (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Missing a gym? Suggest one here"
              onPress={suggestHere}
              style={({ pressed }) => [styles.pill, { backgroundColor: colors.surface, shadowColor: colors.shadow, opacity: pressed ? 0.85 : 1 }]}
            >
              <Icon name="plus" color={colors.text} size={18} />
              <Text style={[styles.pillText, { color: colors.text }]}>Missing a gym?</Text>
            </Pressable>
          )}
          <IconButton icon="locate" label="Show my location" variant="floating" size={48} onPress={() => void recenter()} />
        </View>
        {selected ? (
          <GymSheet key={selected.id} gym={selected} unit={unit} viewerUsername={profile?.username} onClose={() => setSelectedId(null)} />
        ) : null}
      </View>
    </View>
  );
}

/**
 * Moves the map to the user when their position is known.
 *
 * @returns whether location is allowed, for the screen's state
 */
function showLocation(result: LocationResult, map: GymMapHandle | null): LocationState {
  if (result.status === 'granted' && result.position) {
    map?.flyTo(result.position, NEIGHBOURHOOD_ZOOM);
  }
  return result.status;
}

/** Props for {@link GymSheet}. */
interface GymSheetProps {
  readonly gym: GymSummary;
  readonly unit: WeightUnit;
  readonly viewerUsername?: string;
  readonly onClose: () => void;
}

/** The panel for the tapped gym. It slides up, and closes with its button or a drag down. */
function GymSheet({ gym, unit, viewerUsername, onClose }: GymSheetProps) {
  const { colors } = useTheme();
  // Kept in state, not a ref, so the same animated value lasts for the panel's life.
  const [offset] = useState(() => new Animated.Value(320));

  useEffect(() => {
    let cancelled = false;
    void AccessibilityInfo.isReduceMotionEnabled().then((reduce) => {
      if (cancelled) {
        return;
      }
      if (reduce) {
        offset.setValue(0);
      } else {
        Animated.spring(offset, { toValue: 0, bounciness: 0, speed: 16, useNativeDriver: true }).start();
      }
    });
    return () => {
      cancelled = true;
    };
  }, [offset]);

  const drag = useMemo(
    () =>
      PanResponder.create({
        onMoveShouldSetPanResponder: (_event, move) => move.dy > 6 && Math.abs(move.dy) > Math.abs(move.dx),
        onPanResponderMove: (_event, move) => offset.setValue(Math.max(0, move.dy)),
        onPanResponderRelease: (_event, move) => {
          if (move.dy > CLOSE_DISTANCE || move.vy > 1) {
            Animated.timing(offset, { toValue: 400, duration: 160, useNativeDriver: true }).start(onClose);
          } else {
            Animated.spring(offset, { toValue: 0, bounciness: 0, useNativeDriver: true }).start();
          }
        },
        onPanResponderTerminate: () => Animated.spring(offset, { toValue: 0, bounciness: 0, useNativeDriver: true }).start(),
      }),
    [offset, onClose],
  );

  return (
    <Animated.View
      {...drag.panHandlers}
      style={[styles.sheet, { backgroundColor: colors.surface, shadowColor: colors.shadow, transform: [{ translateY: offset }] }]}
    >
      <View style={[styles.handle, { backgroundColor: colors.border }]} />
      <View style={styles.sheetTitleRow}>
        <View style={styles.grow}>
          <Text accessibilityRole="header" numberOfLines={2} style={[styles.gymName, { color: colors.text }]}>
            {gym.name}
          </Text>
          {gym.address ? <Text style={[styles.address, { color: colors.textMuted }]}>{gym.address}</Text> : null}
        </View>
        <IconButton icon="close" label="Close" variant="filled" onPress={onClose} />
      </View>
      <Text style={[styles.sectionTitle, { color: colors.text }]}>Gym records</Text>
      <GymRecordsSummary gymId={gym.id} unit={unit} viewerUsername={viewerUsername} />
      <View style={styles.actions}>
        <View style={styles.grow}>
          <PrimaryButton label="Open board" onPress={() => router.push({ pathname: '/gyms/[id]', params: { id: gym.id } })} />
        </View>
        <View style={styles.grow}>
          <PrimaryButton
            label="Log a lift"
            variant="secondary"
            onPress={() => router.push({ pathname: '/lifts/new', params: { gymId: gym.id } })}
          />
        </View>
      </View>
    </Animated.View>
  );
}

/** A short message floating over the map, with an optional action. */
function Banner({
  tone = 'info',
  children,
  action,
}: {
  readonly tone?: 'info' | 'error';
  readonly children: string;
  readonly action?: { readonly label: string; readonly onPress: () => void };
}) {
  const { colors } = useTheme();
  return (
    <View
      accessibilityRole={tone === 'error' ? 'alert' : undefined}
      style={[styles.banner, { backgroundColor: tone === 'error' ? colors.dangerTint : colors.surface, shadowColor: colors.shadow }]}
    >
      <Text style={[styles.bannerText, { color: tone === 'error' ? colors.danger : colors.text }]}>{children}</Text>
      {action ? (
        <Pressable accessibilityRole="button" accessibilityLabel={action.label} onPress={action.onPress} hitSlop={10}>
          <Text style={[styles.bannerAction, { color: tone === 'error' ? colors.danger : colors.text }]}>{action.label}</Text>
        </Pressable>
      ) : null}
    </View>
  );
}

const shadow = { shadowOpacity: 1, shadowRadius: 12, shadowOffset: { width: 0, height: 2 }, elevation: 4 } as const;

const styles = StyleSheet.create({
  fill: { flex: 1 },
  grow: { flex: 1 },
  top: { position: 'absolute', top: 0, left: 0, right: 0, paddingHorizontal: 16, paddingTop: 8, gap: 8 },
  search: { height: 50, borderRadius: 25, paddingHorizontal: 18, flexDirection: 'row', alignItems: 'center', gap: 10, ...shadow },
  searchText: { fontSize: 16 },
  banner: { flexDirection: 'row', alignItems: 'center', gap: 12, borderRadius: 14, paddingVertical: 12, paddingHorizontal: 14, ...shadow },
  bannerText: { flex: 1, fontSize: 15, lineHeight: 20 },
  bannerAction: { fontSize: 15, fontWeight: '700' },
  bottom: { position: 'absolute', bottom: 0, left: 0, right: 0 },
  floatingRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingHorizontal: 16, paddingBottom: 12 },
  pill: { minHeight: 44, borderRadius: 22, paddingHorizontal: 14, flexDirection: 'row', alignItems: 'center', gap: 6, ...shadow },
  pillText: { fontSize: 15, fontWeight: '600' },
  sheet: {
    borderTopLeftRadius: 28,
    borderTopRightRadius: 28,
    paddingHorizontal: 20,
    paddingTop: 10,
    paddingBottom: 20,
    shadowOpacity: 1,
    shadowRadius: 24,
    shadowOffset: { width: 0, height: -6 },
    elevation: 12,
  },
  handle: { width: 38, height: 5, borderRadius: 3, alignSelf: 'center' },
  sheetTitleRow: { flexDirection: 'row', alignItems: 'flex-start', gap: 12, marginTop: 12 },
  gymName: { fontSize: 22, lineHeight: 27, fontWeight: '700', letterSpacing: -0.2, paddingTop: 4 },
  address: { fontSize: 15, marginTop: 4 },
  sectionTitle: { fontSize: 15, fontWeight: '600', marginTop: 18, marginBottom: 10 },
  actions: { flexDirection: 'row', gap: 10, marginTop: 20 },
});
