import { router } from 'expo-router';
import type { ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { Avatar } from '@/components/Avatar';
import { useTheme } from '@/theme';

/** Props for {@link PersonRow}. */
export interface PersonRowProps {
  readonly username: string;
  readonly displayName?: string | null;
  readonly avatarUrl?: string | null;
  /** A second line under the name, for example "12 lifts at your gyms". */
  readonly detail?: string;
  /** Buttons on the right, such as Accept and Decline. */
  readonly actions?: ReactNode;
  /** Opens the profile when tapped; off for blocked lifters, whose profile would not open. */
  readonly linked?: boolean;
}

/** One lifter in a list: picture, name and username; tapping opens their profile. */
export function PersonRow({ username, displayName, avatarUrl, detail, actions, linked = true }: PersonRowProps) {
  const { colors, spacing, radius } = useTheme();
  const name = displayName ?? username;
  const body = (
    <>
      <Avatar url={avatarUrl} name={name} size={40} />
      <View style={styles.grow}>
        <Text style={{ color: colors.text, fontWeight: '700', fontSize: 16 }}>{name}</Text>
        <Text style={{ color: colors.textMuted, fontSize: 13 }}>{detail ?? `@${username}`}</Text>
      </View>
    </>
  );
  return (
    <View style={[styles.row, { gap: spacing.sm, padding: spacing.sm, borderColor: colors.border, borderRadius: radius.sm, backgroundColor: colors.surface }]}>
      {linked ? (
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={`Open ${name}'s profile`}
          onPress={() => router.push({ pathname: '/users/[username]', params: { username } })}
          style={[styles.row, styles.grow, { gap: spacing.sm }]}
        >
          {body}
        </Pressable>
      ) : (
        <View style={[styles.row, styles.grow, { gap: spacing.sm }]}>{body}</View>
      )}
      {actions ? <View style={[styles.row, { gap: spacing.sm }]}>{actions}</View> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center' },
  grow: { flex: 1 },
});
