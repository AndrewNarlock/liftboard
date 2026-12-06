import { router } from 'expo-router';
import { Modal, Pressable, StyleSheet, Text, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import type { Achievement } from '@/api/schema';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { shortDate } from '@/lib/dates';
import { submitMessage } from '@/lib/forms';
import type { WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { Badge } from './Badge';
import { goalFraction, goalText, shareText, TIER_LABELS } from './badgeRules';
import { useSetShowcase } from './useProgress';

/** Props for {@link AchievementSheet}. */
export interface AchievementSheetProps {
  /** The badge to show, or null when closed. */
  readonly achievement: Achievement | null;
  readonly unit: WeightUnit;
  /** Set on your own page: lets you show the badge on your profile and share it. */
  readonly owner?: { readonly username: string; readonly showcase: readonly string[] };
  readonly onClose: () => void;
}

/** The most badges on a profile. */
const SHOWCASE_SIZE = 3;

/**
 * One badge in detail, in a sheet from the bottom: its name, frame, how to earn it, its XP, and
 * when it was earned or how far along you are. On your own earned badges you can put it on your
 * profile (up to 3) or share it to the feed.
 */
export function AchievementSheet({ achievement, unit, owner, onClose }: AchievementSheetProps) {
  const { colors, radius } = useTheme();
  const insets = useSafeAreaInsets();
  const showcase = useSetShowcase(owner?.username ?? '');
  if (!achievement) {
    return null;
  }
  const shown = owner?.showcase.includes(achievement.key) ?? false;
  const full = (owner?.showcase.length ?? 0) >= SHOWCASE_SIZE;
  const toggle = () => {
    if (!owner) {
      return;
    }
    const keys = shown ? owner.showcase.filter((k) => k !== achievement.key) : [...owner.showcase, achievement.key];
    showcase.mutate(keys);
  };

  return (
    <Modal visible transparent animationType="slide" onRequestClose={onClose}>
      <Pressable accessibilityLabel="Close" style={[styles.scrim, { backgroundColor: colors.scrim }]} onPress={onClose} />
      <View
        accessibilityViewIsModal
        style={[
          styles.sheet,
          { backgroundColor: colors.surface, borderTopLeftRadius: radius.lg, borderTopRightRadius: radius.lg },
          { paddingBottom: insets.bottom + 16 },
        ]}
      >
        <View style={styles.top}>
          <Badge achievement={achievement} size={96} />
          <Text accessibilityRole="header" style={[styles.name, { color: colors.text }]}>
            {achievement.name}
          </Text>
          <Text style={[styles.meta, { color: colors.textMuted }]}>
            {TIER_LABELS[achievement.tier]} · {achievement.xp.toLocaleString()} XP
            {achievement.premium ? ' · Premium' : ''}
            {achievement.verified ? ' · Verified' : ''}
          </Text>
        </View>
        <Text style={[styles.description, { color: colors.text }]}>{achievement.description}</Text>
        {achievement.earned && achievement.earnedAt ? (
          <Text style={[styles.meta, { color: colors.textMuted }]}>Earned {shortDate(achievement.earnedAt)}</Text>
        ) : null}
        {!achievement.earned && achievement.goal ? (
          <View style={styles.goal}>
            <View style={[styles.track, { backgroundColor: colors.fill }]}>
              <View
                style={[styles.bar, { backgroundColor: colors.primary, width: `${goalFraction(achievement.goal) * 100}%` }]}
              />
            </View>
            <Text style={[styles.meta, { color: colors.textMuted }]}>{goalText(achievement.goal, unit)}</Text>
          </View>
        ) : null}
        {!achievement.earned && achievement.premium ? (
          <Text style={[styles.meta, { color: colors.textMuted }]}>
            Only a lift verified by video can earn this. Verifying lifts comes with Premium.
          </Text>
        ) : null}
        {owner && achievement.earned ? (
          <View style={styles.actions}>
            <PrimaryButton
              label={shown ? 'Remove from my profile' : 'Show on my profile'}
              variant="secondary"
              icon={shown ? 'minus' : 'plus'}
              disabled={!shown && full}
              loading={showcase.isPending}
              onPress={toggle}
            />
            {!shown && full ? (
              <Text style={[styles.meta, { color: colors.textMuted }]}>
                You can show {SHOWCASE_SIZE} badges. Remove one first.
              </Text>
            ) : null}
            <FormMessage message={showcase.error ? submitMessage(showcase.error) : undefined} />
            <PrimaryButton
              label="Share to feed"
              variant="secondary"
              icon="feed"
              onPress={() => {
                onClose();
                router.push({ pathname: '/posts/new', params: { text: shareText(achievement.name) } });
              }}
            />
          </View>
        ) : null}
        <PrimaryButton label="Close" onPress={onClose} />
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  scrim: { flex: 1 },
  sheet: { paddingHorizontal: 20, paddingTop: 24, gap: 14 },
  top: { alignItems: 'center', gap: 8 },
  name: { fontSize: 22, fontWeight: '700', textAlign: 'center' },
  meta: { fontSize: 14, textAlign: 'center' },
  description: { fontSize: 16, lineHeight: 22, textAlign: 'center' },
  goal: { gap: 6 },
  track: { height: 8, borderRadius: 4, overflow: 'hidden' },
  bar: { height: 8, borderRadius: 4 },
  actions: { gap: 10 },
});
