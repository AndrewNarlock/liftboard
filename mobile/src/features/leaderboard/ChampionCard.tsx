import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { AccessibilityInfo, Animated, Easing, Pressable, StyleSheet, Text, View, type LayoutChangeEvent } from 'react-native';

import type { BoardRow } from '@/api/schema';
import { Avatar } from '@/components/Avatar';
import { WeightText } from '@/components/WeightText';
import { formatWeight, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { rowDetail } from './BoardRowView';
import type { BoardType } from './labels';

/** Props for {@link ChampionCard}. */
export interface ChampionCardProps {
  /** The board's first row. */
  readonly row: BoardRow;
  readonly unit: WeightUnit;
  /** The board, whose plate color the card wears. */
  readonly board: BoardType;
}

/** The medal's gold, with dark text that meets 4.5:1 on it. */
const GOLD = '#F5C542';
const ON_GOLD = '#3B2A00';
/** How long one shimmer pass takes, and the pause before the next. */
const SWEEP_MS = 1400;
const PAUSE_MS = 2200;
const BAND_WIDTH = 90;

/**
 * First place on a board, shown as a card in the lift's plate color with a gold medal, the
 * lifter's picture (the default one until profile pictures return) and name, and the weight. A
 * band of light sweeps across it every few seconds, unless the phone asks for reduced motion.
 * Tapping opens the lifter's profile when the server allows it; a long press reports the lift.
 */
export function ChampionCard({ row, unit, board }: ChampionCardProps) {
  const { plates } = useTheme();
  const plate = plates[board];
  const name = row.lifter.displayName ?? row.lifter.username;
  const detail = rowDetail(row, unit);
  const reportable = row.liftId != null && !row.isViewer;
  const reportLift = () =>
    router.push({ pathname: '/report', params: { targetType: 'LIFT', targetId: row.liftId as string } });

  return (
    <Pressable
      accessibilityRole={row.lifter.canOpenProfile ? 'button' : 'text'}
      accessibilityLabel={`First place: ${name}${row.isViewer ? ' (you)' : ''}, ${formatWeight(row.scoreKg, unit)}${detail ? `, ${detail}` : ''}`}
      accessibilityHint={reportable ? 'Long press to report this lift' : undefined}
      accessibilityActions={reportable ? [{ name: 'report', label: 'Report this lift' }] : undefined}
      onAccessibilityAction={(event) => {
        if (event.nativeEvent.actionName === 'report') {
          reportLift();
        }
      }}
      onLongPress={reportable ? reportLift : undefined}
      onPress={
        row.lifter.canOpenProfile
          ? () => router.push({ pathname: '/users/[username]', params: { username: row.lifter.username } })
          : undefined
      }
      style={({ pressed }) => [styles.card, { backgroundColor: plate.color, opacity: pressed ? 0.85 : 1 }]}
    >
      <Shimmer />
      <View style={styles.top}>
        <View style={[styles.medal, { borderColor: plate.on }]}>
          <Text style={styles.medalText}>1</Text>
        </View>
        <Text style={[styles.label, { color: plate.on }]}>FIRST PLACE</Text>
      </View>
      <View style={styles.body}>
        <View style={[styles.ring, { borderColor: GOLD }]}>
          <Avatar url={row.lifter.avatarUrl} name={name} size={60} tone={{ background: plate.on, text: plate.color }} />
        </View>
        <View style={styles.who}>
          <Text numberOfLines={1} style={[styles.name, { color: plate.on }]}>
            {name}
            {row.isViewer ? ' (you)' : ''}
          </Text>
          <Text numberOfLines={1} style={[styles.username, { color: plate.on }]}>
            @{row.lifter.username}
          </Text>
        </View>
        <View style={styles.score}>
          <WeightText kg={row.scoreKg} unit={unit} size={28} color={plate.on} unitColor={plate.on} />
          {detail ? <Text style={[styles.detail, { color: plate.on }]}>{detail}</Text> : null}
        </View>
      </View>
    </Pressable>
  );
}

/** A soft band of light that sweeps across its parent now and then. */
function Shimmer() {
  const [width, setWidth] = useState(0);
  const [reduceMotion, setReduceMotion] = useState(true);
  const [progress] = useState(() => new Animated.Value(0));

  useEffect(() => {
    let active = true;
    void AccessibilityInfo.isReduceMotionEnabled().then((reduced) => {
      if (active) {
        setReduceMotion(reduced);
      }
    });
    const subscription = AccessibilityInfo.addEventListener('reduceMotionChanged', setReduceMotion);
    return () => {
      active = false;
      subscription.remove();
    };
  }, []);

  useEffect(() => {
    if (reduceMotion || width === 0) {
      return undefined;
    }
    const loop = Animated.loop(
      Animated.sequence([
        Animated.timing(progress, { toValue: 1, duration: SWEEP_MS, easing: Easing.inOut(Easing.quad), useNativeDriver: true }),
        Animated.delay(PAUSE_MS),
        Animated.timing(progress, { toValue: 0, duration: 0, useNativeDriver: true }),
      ]),
    );
    loop.start();
    return () => loop.stop();
  }, [progress, reduceMotion, width]);

  const onLayout = (event: LayoutChangeEvent) => setWidth(event.nativeEvent.layout.width);
  const translateX = progress.interpolate({ inputRange: [0, 1], outputRange: [-BAND_WIDTH * 2, width + BAND_WIDTH] });

  return (
    <View testID="champion-shimmer-area" pointerEvents="none" style={StyleSheet.absoluteFill} onLayout={onLayout}>
      {reduceMotion || width === 0 ? null : (
        <Animated.View
          testID="champion-shimmer"
          style={[styles.band, { transform: [{ translateX }, { rotate: '18deg' }] }]}
        />
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  card: { borderRadius: 22, padding: 16, gap: 12, overflow: 'hidden' },
  top: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  medal: {
    width: 28,
    height: 28,
    borderRadius: 14,
    borderWidth: 2,
    backgroundColor: GOLD,
    alignItems: 'center',
    justifyContent: 'center',
  },
  medalText: { color: ON_GOLD, fontSize: 15, fontWeight: '900' },
  label: { fontSize: 12, fontWeight: '800', letterSpacing: 1.6 },
  body: { flexDirection: 'row', alignItems: 'center', gap: 12 },
  ring: { borderWidth: 3, borderRadius: 40, padding: 2 },
  who: { flex: 1, minWidth: 0 },
  name: { fontSize: 19, fontWeight: '800' },
  username: { fontSize: 13, opacity: 0.85, marginTop: 2 },
  score: { alignItems: 'flex-end' },
  detail: { fontSize: 13, opacity: 0.9, marginTop: 2 },
  band: {
    position: 'absolute',
    top: -40,
    bottom: -40,
    width: BAND_WIDTH,
    backgroundColor: 'rgba(255, 255, 255, 0.28)',
  },
});
