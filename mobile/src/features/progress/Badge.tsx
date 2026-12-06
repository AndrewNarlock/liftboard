import { useEffect, useState } from 'react';
import { Animated, Easing, StyleSheet, Text, View } from 'react-native';

import type { Achievement } from '@/api/schema';
import { Icon } from '@/components/Icon';
import { useTheme } from '@/theme';

import { badgeArt, burstAngles, TIER_COLORS, TIER_LOOKS } from './badgeRules';
import { useReducedMotion } from './useReducedMotion';

/** Props for {@link Badge}. */
export interface BadgeProps {
  readonly achievement: Pick<Achievement, 'key' | 'category' | 'tier' | 'secret' | 'earned' | 'verified'>;
  /** Width and height in points. */
  readonly size?: number;
}

/** How long one shimmer pass takes, and the pause before the next. */
const SWEEP_MS = 1300;
const PAUSE_MS = 2600;
const SPARKLE_SPOTS = [
  { top: 0.02, left: 0.72 },
  { top: 0.74, left: 0.04 },
  { top: 0.1, left: 0.06 },
] as const;

/**
 * One badge. Easy badges look plain and harder ones get flashier (`TIER_LOOKS`): bronze is a flat
 * circle, silver an eight-point rosette, gold a twelve-point burst with a gloss and a sparkle, and
 * platinum a sixteen-point burst with a halo, sparkles and a band of light that sweeps across it
 * (still when the phone asks for reduced motion). Plate clubs show the number of plates on the
 * lift's plate color; other badges show an icon. A badge not yet earned keeps its tier's outline in
 * grey with no shine, and a secret one shows a question mark. A badge reached with a verified lift
 * gets a green check. Decoration only: the row or button around it carries the label screen readers
 * announce.
 */
export function Badge({ achievement, size = 56 }: BadgeProps) {
  const { colors, plates } = useTheme();
  const art = badgeArt(achievement);
  const earned = achievement.earned;
  const look = TIER_LOOKS[achievement.tier];
  const frame = earned ? TIER_COLORS[achievement.tier] : colors.border;
  const disc = Math.round(size * look.disc);
  const rimWidth = Math.max(2, Math.round(size * 0.04));
  const plate = art.kind === 'plate' ? plates[art.plate] : undefined;
  const fill = earned && plate ? plate.color : colors.fill;
  const ink = earned ? (plate ? plate.on : colors.text) : colors.textMuted;
  const burstSide = Math.round((size * 0.94) / Math.SQRT2);
  const shiny = earned;

  return (
    <View
      accessible={false}
      importantForAccessibility="no-hide-descendants"
      testID={`badge-${achievement.key}`}
      style={[styles.box, { width: size, height: size }]}
    >
      {shiny && look.glow ? (
        <View
          testID="badge-glow"
          style={[styles.abs, { width: size, height: size, borderRadius: size / 2, backgroundColor: frame, opacity: 0.28 }]}
        />
      ) : null}
      {look.points === 0 ? (
        <View style={[styles.abs, { width: size, height: size, borderRadius: size / 2, backgroundColor: frame }]} />
      ) : (
        burstAngles(look.points).map((angle) => (
          <View
            key={angle}
            testID="badge-point"
            style={[
              styles.abs,
              {
                width: burstSide,
                height: burstSide,
                borderRadius: burstSide * 0.14,
                backgroundColor: frame,
                transform: [{ rotate: `${angle}deg` }],
              },
            ]}
          />
        ))
      )}
      {shiny && look.rim ? (
        <View
          style={[
            styles.abs,
            { width: disc + rimWidth * 2, height: disc + rimWidth * 2, borderRadius: disc, backgroundColor: look.rim },
          ]}
        />
      ) : null}
      <View style={[styles.disc, { width: disc, height: disc, borderRadius: disc / 2, backgroundColor: fill }]}>
        {art.kind === 'icon' ? <Icon name={art.icon} color={ink} size={Math.round(disc * 0.52)} /> : null}
        {art.kind === 'plate' ? (
          <Text style={[styles.text, { color: ink, fontSize: Math.round(disc * (art.text.length > 1 ? 0.36 : 0.52)) }]}>
            {art.text}
          </Text>
        ) : null}
        {art.kind === 'hidden' ? (
          <Text style={[styles.text, { color: ink, fontSize: Math.round(disc * 0.52) }]}>?</Text>
        ) : null}
        {shiny && look.gloss ? (
          <View pointerEvents="none" style={[styles.gloss, { height: disc * 0.48, borderBottomLeftRadius: disc, borderBottomRightRadius: disc }]} />
        ) : null}
        {shiny && look.shimmer ? <Shimmer disc={disc} /> : null}
      </View>
      {shiny
        ? SPARKLE_SPOTS.slice(0, look.sparkles).map((spot) => (
            <Sparkle key={`${spot.top}-${spot.left}`} size={Math.max(6, Math.round(size * 0.16))} top={spot.top * size} left={spot.left * size} />
          ))
        : null}
      {earned && achievement.verified ? (
        <View
          style={[
            styles.check,
            { backgroundColor: colors.success, borderColor: colors.background, width: size * 0.36, height: size * 0.36 },
          ]}
        >
          <Icon name="check" color={colors.background} size={Math.round(size * 0.22)} />
        </View>
      ) : null}
    </View>
  );
}

/** A small four-point star: two thin crossed bars with a bright centre. */
function Sparkle({ size, top, left }: { readonly size: number; readonly top: number; readonly left: number }) {
  const bar = Math.max(2, Math.round(size * 0.22));
  return (
    <View testID="badge-sparkle" pointerEvents="none" style={[styles.sparkle, { width: size, height: size, top, left }]}>
      <View style={[styles.sparkleBar, { width: bar, height: size, borderRadius: bar }]} />
      <View style={[styles.sparkleBar, { width: size, height: bar, borderRadius: bar }]} />
    </View>
  );
}

/** A band of light that sweeps across the disc every few seconds, unless the phone asks for reduced motion. */
function Shimmer({ disc }: { readonly disc: number }) {
  const reduced = useReducedMotion();
  const [progress] = useState(() => new Animated.Value(0));
  // Badges side by side should not flash in step.
  const [offset] = useState(() => Math.round(Math.random() * PAUSE_MS));

  useEffect(() => {
    if (reduced) {
      return undefined;
    }
    const loop = Animated.loop(
      Animated.sequence([
        Animated.timing(progress, { toValue: 1, duration: SWEEP_MS, easing: Easing.inOut(Easing.quad), useNativeDriver: true }),
        Animated.delay(PAUSE_MS),
        Animated.timing(progress, { toValue: 0, duration: 0, useNativeDriver: true }),
      ]),
    );
    const start = setTimeout(() => loop.start(), offset);
    return () => {
      clearTimeout(start);
      loop.stop();
    };
  }, [progress, reduced, offset]);

  if (reduced) {
    return null;
  }
  const band = Math.round(disc * 0.32);
  const translateX = progress.interpolate({ inputRange: [0, 1], outputRange: [-disc, disc] });
  return (
    <Animated.View
      testID="badge-shimmer"
      pointerEvents="none"
      style={[
        styles.band,
        { width: band, height: disc * 1.6, top: -disc * 0.3, left: (disc - band) / 2, transform: [{ translateX }, { rotate: '20deg' }] },
      ]}
    />
  );
}

const styles = StyleSheet.create({
  box: { alignItems: 'center', justifyContent: 'center' },
  abs: { position: 'absolute' },
  disc: { alignItems: 'center', justifyContent: 'center', overflow: 'hidden' },
  text: { fontWeight: '800', letterSpacing: -0.5 },
  gloss: { position: 'absolute', top: 0, left: 0, right: 0, backgroundColor: 'rgba(255, 255, 255, 0.22)' },
  band: { position: 'absolute', backgroundColor: 'rgba(255, 255, 255, 0.55)' },
  sparkle: { position: 'absolute', alignItems: 'center', justifyContent: 'center' },
  sparkleBar: { position: 'absolute', backgroundColor: '#FFFFFF' },
  check: {
    position: 'absolute',
    right: -2,
    bottom: -2,
    borderRadius: 999,
    borderWidth: 2,
    alignItems: 'center',
    justifyContent: 'center',
  },
});
