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

/** Followers, following and friends counts in one line; each opens its list when allowed. */
export function FollowCounts({ username, followers, following, friends, canOpen, isSelf }: FollowCountsProps) {
  return (
    <View style={styles.row}>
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
      hitSlop={8}
      style={({ pressed }) => [styles.count, { opacity: pressed ? 0.6 : 1 }]}
    >
      <Text style={[styles.label, { color: colors.textMuted }]}>
        <Text style={[styles.value, { color: colors.text }]}>{value}</Text> {label.toLowerCase()}
      </Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', flexWrap: 'wrap', columnGap: 20, rowGap: 4 },
  count: { minHeight: 44, justifyContent: 'center' },
  value: { fontSize: 16, fontWeight: '700' },
  label: { fontSize: 15 },
});
