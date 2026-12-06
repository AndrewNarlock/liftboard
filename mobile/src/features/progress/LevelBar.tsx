import { StyleSheet, Text, View } from 'react-native';

import type { Level } from '@/api/schema';
import { useTheme } from '@/theme';

import { levelProgress } from './badgeRules';

/** Props for {@link LevelBar}. */
export interface LevelBarProps {
  readonly level: Level;
}

/** The XP into the current level as a bar, with "240 of 387 XP to level 4" under it. */
export function LevelBar({ level }: LevelBarProps) {
  const { colors } = useTheme();
  const { into, needed, fraction } = levelProgress(level);
  const label =
    level.nextLevelXp == null
      ? `${level.totalXp.toLocaleString()} XP, the top level`
      : `${into.toLocaleString()} of ${needed.toLocaleString()} XP to level ${level.level + 1}`;
  return (
    <View
      accessible
      accessibilityRole="progressbar"
      accessibilityLabel={`Level ${level.level}. ${label}`}
      accessibilityValue={{ min: 0, max: 100, now: Math.round(fraction * 100) }}
      style={styles.wrap}
    >
      <View style={[styles.track, { backgroundColor: colors.fill }]}>
        <View style={[styles.bar, { backgroundColor: colors.primary, width: `${fraction * 100}%` }]} />
      </View>
      <Text style={[styles.text, { color: colors.textMuted }]}>{label}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: { gap: 6 },
  track: { height: 8, borderRadius: 4, overflow: 'hidden' },
  bar: { height: 8, borderRadius: 4 },
  text: { fontSize: 13 },
});
