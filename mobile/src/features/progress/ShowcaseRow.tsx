import { router } from 'expo-router';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import type { Achievement } from '@/api/schema';
import { Icon } from '@/components/Icon';
import { useTheme } from '@/theme';

import { Badge } from './Badge';

/** Props for {@link ShowcaseRow}. */
export interface ShowcaseRowProps {
  /** The badges picked for the profile, in order. */
  readonly showcase: readonly Achievement[];
  /** Whose profile: the achievements page opens for them. */
  readonly username: string;
  readonly isSelf: boolean;
  /** How many badges they have earned, for the link. */
  readonly earnedCount: number;
}

/**
 * The badges under a profile's name: up to 3 the owner picked, and a link to every badge. On your
 * own profile with none picked, it invites you to pick some; on someone else's it shows only the
 * link.
 */
export function ShowcaseRow({ showcase, username, isSelf, earnedCount }: ShowcaseRowProps) {
  const { colors, radius } = useTheme();
  const open = () =>
    isSelf ? router.push('/achievements') : router.push({ pathname: '/achievements/[username]', params: { username } });

  return (
    <View style={styles.wrap}>
      {showcase.length > 0 ? (
        <View style={styles.badges} accessibilityRole="list" accessibilityLabel="Badges on show">
          {showcase.map((a) => (
            <Pressable
              key={a.key}
              accessibilityRole="button"
              accessibilityLabel={`${a.name} badge`}
              accessibilityHint="Opens every badge"
              onPress={open}
              style={styles.item}
            >
              <Badge achievement={a} size={52} />
              <Text numberOfLines={2} style={[styles.name, { color: colors.text }]}>
                {a.name}
              </Text>
            </Pressable>
          ))}
        </View>
      ) : isSelf ? (
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Pick badges to show on your profile"
          onPress={open}
          style={[styles.empty, { borderColor: colors.border, borderRadius: radius.md }]}
        >
          <Icon name="trophy" color={colors.textMuted} size={20} />
          <Text style={[styles.emptyText, { color: colors.textMuted }]}>Pick badges to show</Text>
        </Pressable>
      ) : null}
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={isSelf ? 'Achievements' : `Achievements, ${earnedCount} earned`}
        onPress={open}
        style={styles.link}
      >
        <Text style={[styles.linkText, { color: colors.text }]}>
          Achievements{earnedCount > 0 ? ` (${earnedCount})` : ''}
        </Text>
        <Icon name="chevron-right" color={colors.textMuted} size={18} />
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: { gap: 8 },
  badges: { flexDirection: 'row', gap: 12 },
  item: { flex: 1, alignItems: 'center', gap: 6, minHeight: 44 },
  name: { fontSize: 12, fontWeight: '600', textAlign: 'center' },
  empty: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 8,
    minHeight: 52,
    borderWidth: 1,
    borderStyle: 'dashed',
  },
  emptyText: { fontSize: 15, fontWeight: '600' },
  link: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', minHeight: 44 },
  linkText: { fontSize: 16, fontWeight: '600' },
});
