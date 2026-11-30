import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';

import { PrimaryButton } from '@/components/PrimaryButton';
import { submitMessage } from '@/lib/forms';
import type { WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { PostCard } from './PostCard';
import { useUserPosts } from './useFeed';

/** Props for {@link UserPosts}. */
export interface UserPostsProps {
  readonly username: string;
  readonly unit: WeightUnit;
}

/** A lifter's posts on their profile, newest first, a page at a time. */
export function UserPosts({ username, unit }: UserPostsProps) {
  const { colors, spacing } = useTheme();
  const posts = useUserPosts(username);
  const list = posts.data?.pages.flatMap((page) => page.posts) ?? [];
  return (
    <View style={{ gap: spacing.sm }}>
      <Text accessibilityRole="header" style={[styles.heading, { color: colors.text }]}>
        Posts
      </Text>
      {posts.isPending ? <ActivityIndicator accessibilityLabel="Loading posts" color={colors.primary} /> : null}
      {posts.isError ? <Text style={{ color: colors.textMuted }}>{submitMessage(posts.error)}</Text> : null}
      {posts.isSuccess && list.length === 0 ? <Text style={{ color: colors.textMuted }}>No posts yet.</Text> : null}
      {list.map((post) => (
        <PostCard key={post.id} post={post} unit={unit} />
      ))}
      {posts.hasNextPage ? (
        <PrimaryButton label="Show more posts" variant="secondary" loading={posts.isFetchingNextPage} onPress={() => void posts.fetchNextPage()} />
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  heading: { fontSize: 18, fontWeight: '700' },
});
