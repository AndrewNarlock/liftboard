import { useEffect, useState } from 'react';
import { AccessibilityInfo, Animated, Easing, Modal, StyleSheet, Text, View } from 'react-native';

import { PrimaryButton } from '@/components/PrimaryButton';
import { useTheme } from '@/theme';

import { Badge } from './Badge';
import { useMarkProgressSeen, useMyProgress } from './useProgress';

/** The most new badges listed by name; the rest are counted. */
const MAX_LISTED = 3;

/**
 * Celebrates new badges and level-ups once, in a card over whatever screen is open (docs/PLAN.md
 * section 18.5). The server works them out right after a lift, post or follow is saved; the app
 * re-reads progress after those, and this shows whatever it has not shown yet. "Nice" marks them
 * shown. The card pops in, unless the phone asks for reduced motion.
 */
export function CelebrationOverlay() {
  const { colors, radius } = useTheme();
  const { data } = useMyProgress();
  const seen = useMarkProgressSeen();
  const [scale] = useState(() => new Animated.Value(1));
  const [reduceMotion, setReduceMotion] = useState(true);

  const unseen = data?.unseen ?? [];
  const levelUpFrom = data?.levelUpFrom ?? undefined;
  const visible = !!data && (unseen.length > 0 || levelUpFrom != null) && !seen.isPending;

  useEffect(() => {
    let active = true;
    void AccessibilityInfo.isReduceMotionEnabled().then((reduced) => {
      if (active) {
        setReduceMotion(reduced);
      }
    });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (!visible || reduceMotion) {
      scale.setValue(1);
      return;
    }
    scale.setValue(0.85);
    Animated.timing(scale, { toValue: 1, duration: 260, easing: Easing.out(Easing.back(1.6)), useNativeDriver: true }).start();
  }, [visible, reduceMotion, scale]);

  if (!visible || !data) {
    return null;
  }
  const listed = unseen.slice(0, MAX_LISTED);
  const more = unseen.length - listed.length;
  const xp = unseen.reduce((sum, a) => sum + a.xp, 0);
  const title = levelUpFrom != null ? `Level ${data.level.level}!` : unseen.length === 1 ? 'New badge!' : 'New badges!';

  return (
    <Modal visible transparent animationType="fade" onRequestClose={() => seen.mutate()}>
      <View style={[styles.scrim, { backgroundColor: colors.scrim }]}>
        <Animated.View
          accessibilityViewIsModal
          style={[styles.card, { backgroundColor: colors.surface, borderRadius: radius.lg, transform: [{ scale }] }]}
        >
          <Text accessibilityRole="header" style={[styles.title, { color: colors.text }]}>
            {title}
          </Text>
          {levelUpFrom != null ? (
            <Text style={[styles.line, { color: colors.textMuted }]}>
              You went from level {levelUpFrom} to level {data.level.level}.
            </Text>
          ) : null}
          {listed.length > 0 ? (
            <View style={styles.badges}>
              {listed.map((a) => (
                <View key={a.key} style={styles.badge} accessible accessibilityLabel={`${a.name} badge, ${a.xp} XP`}>
                  <Badge achievement={a} size={64} />
                  <Text numberOfLines={2} style={[styles.name, { color: colors.text }]}>
                    {a.name}
                  </Text>
                </View>
              ))}
            </View>
          ) : null}
          {more > 0 ? (
            <Text style={[styles.line, { color: colors.textMuted }]}>And {more} more on your achievements page.</Text>
          ) : null}
          {xp > 0 ? <Text style={[styles.xp, { color: colors.text }]}>+{xp.toLocaleString()} XP</Text> : null}
          <PrimaryButton label="Nice" onPress={() => seen.mutate()} />
        </Animated.View>
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  scrim: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: 24 },
  card: { width: '100%', maxWidth: 420, padding: 24, gap: 14, alignItems: 'stretch' },
  title: { fontSize: 26, fontWeight: '800', textAlign: 'center' },
  line: { fontSize: 15, textAlign: 'center' },
  badges: { flexDirection: 'row', justifyContent: 'center', gap: 16 },
  badge: { alignItems: 'center', gap: 6, width: 88 },
  name: { fontSize: 13, fontWeight: '600', textAlign: 'center' },
  xp: { fontSize: 18, fontWeight: '700', textAlign: 'center' },
});
