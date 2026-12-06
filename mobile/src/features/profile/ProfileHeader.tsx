import { StyleSheet, Text, View } from 'react-native';

import { Avatar } from '@/components/Avatar';
import { useTheme } from '@/theme';

/** Props for {@link ProfileHeader}. */
export interface ProfileHeaderProps {
  /** The display name, or the username when there is none. */
  readonly name: string;
  readonly username: string;
  readonly avatarUrl?: string;
  readonly bio?: string;
  /** A short line under the username, such as "Follows you". */
  readonly note?: string;
  /** Short facts shown as chips, such as the division. */
  readonly chips?: readonly string[];
  /** The lifter's level, shown next to the name (docs/PLAN.md section 18). */
  readonly level?: number;
}

/** The top of a profile: picture, name and username side by side, then the bio and fact chips. */
export function ProfileHeader({ name, username, avatarUrl, bio, note, chips = [], level }: ProfileHeaderProps) {
  const { colors } = useTheme();
  return (
    <View style={styles.header}>
      <View style={styles.identity}>
        <Avatar url={avatarUrl} name={name} size={68} />
        <View style={styles.names}>
          <Text accessibilityRole="header" numberOfLines={2} style={[styles.name, { color: colors.text }]}>
            {name}
          </Text>
          <View style={styles.handle}>
            <Text style={[styles.username, { color: colors.textMuted }]}>@{username}</Text>
            {level != null ? (
              <View style={[styles.level, { backgroundColor: colors.primary }]}>
                <Text style={[styles.levelText, { color: colors.onPrimary }]}>Level {level}</Text>
              </View>
            ) : null}
          </View>
          {note ? <Text style={[styles.username, { color: colors.textMuted }]}>{note}</Text> : null}
        </View>
      </View>
      {bio ? <Text style={[styles.bio, { color: colors.text }]}>{bio}</Text> : null}
      {chips.length > 0 ? (
        <View style={styles.chips}>
          {chips.map((chip) => (
            <View key={chip} style={[styles.chip, { backgroundColor: colors.fill }]}>
              <Text style={[styles.chipText, { color: colors.text }]}>{chip}</Text>
            </View>
          ))}
        </View>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  header: { gap: 12 },
  identity: { flexDirection: 'row', alignItems: 'center', gap: 14 },
  names: { flex: 1, minWidth: 0, gap: 2 },
  name: { fontSize: 24, lineHeight: 29, fontWeight: '700', letterSpacing: -0.3 },
  username: { fontSize: 15 },
  handle: { flexDirection: 'row', alignItems: 'center', flexWrap: 'wrap', gap: 8 },
  level: { borderRadius: 10, paddingHorizontal: 8, paddingVertical: 2 },
  levelText: { fontSize: 13, fontWeight: '700' },
  bio: { fontSize: 16, lineHeight: 22 },
  chips: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  chip: { borderRadius: 14, paddingHorizontal: 12, paddingVertical: 6 },
  chipText: { fontSize: 14, fontWeight: '500' },
});
