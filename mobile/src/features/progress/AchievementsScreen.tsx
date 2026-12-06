import { useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import type { Achievement } from '@/api/schema';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { useMyProfile } from '../profile/useMyProfile';

import { AchievementSheet } from './AchievementSheet';
import { Badge } from './Badge';
import { bySection, CATEGORY_LABELS, goalText } from './badgeRules';
import { LevelBar } from './LevelBar';
import { useAchievements } from './useProgress';

/** Props for {@link AchievementsScreen}. */
export interface AchievementsScreenProps {
  /** Whose badges; your own when absent. */
  readonly username?: string;
}

/**
 * Every badge, by section (docs/PLAN.md section 18.5). On your own page every badge is listed:
 * earned ones in color with the date, the rest grey with how far along you are, Premium ones with a
 * tag, and secret ones as question marks. Someone else's page lists only what they earned, and
 * nothing but the level if their profile is followers-only and you do not follow them.
 */
export function AchievementsScreen({ username }: AchievementsScreenProps) {
  const { colors, radius } = useTheme();
  const me = useMyProfile();
  const unit = me.data?.unitPreference ?? 'KG';
  const isSelf = !username || username.toLowerCase() === me.data?.username.toLowerCase();
  const who = username ?? me.data?.username;
  const { data: page, error, isPending, refetch, isRefetching } = useAchievements(who);
  const [open, setOpen] = useState<Achievement | null>(null);

  if (!who || isPending) {
    return (
      <Screen edges={['left', 'right', 'bottom']}>
        <ActivityIndicator accessibilityLabel="Loading achievements" color={colors.text} />
      </Screen>
    );
  }
  if (error || !page) {
    return (
      <Screen title="Achievements" edges={['left', 'right', 'bottom']}>
        <FormMessage message={error?.status === 404 ? 'This lifter is not available.' : submitMessage(error)} />
        {error?.status === 404 ? null : (
          <PrimaryButton label="Try again" onPress={() => void refetch()} loading={isRefetching} />
        )}
      </Screen>
    );
  }

  const showcaseKeys = page.showcase.map((a) => a.key);
  return (
    <Screen
      title="Achievements"
      subtitle={isSelf ? undefined : `@${who}`}
      edges={['left', 'right', 'bottom']}
      onRefresh={() => void refetch()}
      refreshing={isRefetching}
    >
      <View style={[styles.summary, { backgroundColor: colors.fill, borderRadius: radius.md }]}>
        <View style={styles.summaryTop}>
          <Text style={[styles.level, { color: colors.text }]}>Level {page.level.level}</Text>
          {page.visible ? (
            <Text style={[styles.count, { color: colors.textMuted }]}>
              {page.earnedCount} of {page.totalCount} earned
            </Text>
          ) : null}
        </View>
        {isSelf ? <LevelBar level={page.level} /> : null}
      </View>
      {!page.visible ? (
        <Text style={[styles.note, { color: colors.textMuted }]}>
          This profile is for followers only. Follow to see their badges.
        </Text>
      ) : null}
      {page.visible && !isSelf && page.achievements.length === 0 ? (
        <Text style={[styles.note, { color: colors.textMuted }]}>No badges yet.</Text>
      ) : null}
      {bySection(page.achievements).map((section) => (
        <View key={section.category} style={styles.section}>
          <Text accessibilityRole="header" style={[styles.heading, { color: colors.text }]}>
            {CATEGORY_LABELS[section.category]}
          </Text>
          <View style={styles.grid}>
            {section.items.map((a) => (
              <Pressable
                key={a.key}
                accessibilityRole="button"
                accessibilityLabel={cellLabel(a, unit)}
                onPress={() => setOpen(a)}
                style={({ pressed }) => [styles.cell, { opacity: pressed ? 0.7 : 1 }]}
              >
                <Badge achievement={a} />
                <Text numberOfLines={2} style={[styles.name, { color: a.earned ? colors.text : colors.textMuted }]}>
                  {a.name}
                </Text>
                {!a.earned && a.premium ? (
                  <View style={[styles.tag, { backgroundColor: colors.primary }]}>
                    <Text style={[styles.tagText, { color: colors.onPrimary }]}>Premium</Text>
                  </View>
                ) : !a.earned && a.goal && a.goal.unit !== 'DONE' ? (
                  <Text numberOfLines={1} style={[styles.progress, { color: colors.textMuted }]}>
                    {goalText(a.goal, unit)}
                  </Text>
                ) : null}
              </Pressable>
            ))}
          </View>
        </View>
      ))}
      <AchievementSheet
        achievement={open}
        unit={unit}
        owner={isSelf ? { username: who, showcase: showcaseKeys } : undefined}
        onClose={() => setOpen(null)}
      />
    </Screen>
  );
}

function cellLabel(a: Achievement, unit: 'KG' | 'LB'): string {
  if (a.earned) {
    return `${a.name}, earned${a.verified ? ', verified' : ''}`;
  }
  if (a.premium) {
    return `${a.name}, Premium, not earned`;
  }
  return `${a.name}, not earned${a.goal && a.goal.unit !== 'DONE' ? `, ${goalText(a.goal, unit)}` : ''}`;
}

const styles = StyleSheet.create({
  summary: { padding: 16, gap: 12 },
  summaryTop: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'baseline' },
  level: { fontSize: 22, fontWeight: '800' },
  count: { fontSize: 14 },
  note: { fontSize: 15, lineHeight: 21 },
  section: { gap: 12 },
  heading: { fontSize: 18, fontWeight: '700' },
  grid: { flexDirection: 'row', flexWrap: 'wrap', rowGap: 18 },
  cell: { width: '33.33%', alignItems: 'center', gap: 6, paddingHorizontal: 4, minHeight: 44 },
  name: { fontSize: 13, fontWeight: '600', textAlign: 'center' },
  progress: { fontSize: 12 },
  tag: { borderRadius: 8, paddingHorizontal: 6, paddingVertical: 2 },
  tagText: { fontSize: 11, fontWeight: '700' },
});
