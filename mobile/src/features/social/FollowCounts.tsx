import { router } from 'expo-router';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { useTheme } from '@/theme';

/** Props for {@link FollowCounts}. */
export interface FollowCountsProps {
  readonly username: string;
  readonly followers: number;
  readonly following: number;
  readonly friends: number;
  /** Whether the lists can be opened (a followers-only profile hides them from non-followers). */
  readonly canOpen: boolean;
  /** On your own profile the friends count opens your friends list. */
  readonly isSelf: boolean;
}

/** Followers, following and friends counts; each opens its list when allowed. */
export function FollowCounts({ username, followers, following, friends, canOpen, isSelf }: FollowCountsProps) {
  const { spacing } = useTheme();
  return (
    <View style={[styles.row, { gap: spacing.lg }]}>
      <Count
        label="Followers"
        value={followers}
        onPress={canOpen ? () => router.push({ pathname: '/people/[kind]', params: { kind: 'followers', username } }) : undefined}
      />
      <Count
        label="Following"
        value={following}
        onPress={canOpen ? () => router.push({ pathname: '/people/[kind]', params: { kind: 'following', username } }) : undefined}
      />
      <Count
        label="Friends"
        value={friends}
        onPress={isSelf ? () => router.push({ pathname: '/people/[kind]', params: { kind: 'friends' } }) : undefined}
      />
    </View>
  );
}

function Count({ label, value, onPress }: { readonly label: string; readonly value: number; readonly onPress?: () => void }) {
  const { colors } = useTheme();
  return (
    <Pressable
      accessibilityRole={onPress ? 'button' : 'text'}
      accessibilityLabel={`${value} ${label.toLowerCase()}`}
      onPress={onPress}
      disabled={!onPress}
      style={styles.count}
    >
      <Text style={{ color: colors.text, fontSize: 18, fontWeight: '700' }}>{value}</Text>
      <Text style={{ color: onPress ? colors.primary : colors.textMuted, fontSize: 13 }}>{label}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', justifyContent: 'center' },
  count: { alignItems: 'center', minWidth: 64 },
});
