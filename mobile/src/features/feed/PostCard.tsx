import { router } from 'expo-router';
import { useState } from 'react';
import { Image, Pressable, StyleSheet, Text, View } from 'react-native';

import { absoluteUrl } from '@/api/client';
import type { Post } from '@/api/schema';
import { Avatar } from '@/components/Avatar';
import { timeAgo } from '@/lib/dates';
import { submitMessage } from '@/lib/forms';
import { formatWeight, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { BOARD_LABELS, ordinal } from '../leaderboard/labels';
import { ReportLink } from '../safety/ReportLink';

import { useDeletePost, useToggleLike } from './useFeed';

/** Props for {@link PostCard}. */
export interface PostCardProps {
  readonly post: Post;
  readonly unit: WeightUnit;
  /** Tapping the comment count opens the post; off on the post's own screen. */
  readonly linkToPost?: boolean;
  /** Called after the post is deleted, for example to leave its screen. */
  readonly onDeleted?: () => void;
}

/** What a record post's rank change says, for example `Moved from 4th to 1st`. */
export function rankChangeText(oldRank?: number | null, newRank?: number | null): string | null {
  if (newRank == null) {
    return null;
  }
  if (oldRank == null) {
    return `Entered the board in ${ordinal(newRank)}`;
  }
  if (oldRank === newRank) {
    return `Holds ${ordinal(newRank)}`;
  }
  return `Moved from ${ordinal(oldRank)} to ${ordinal(newRank)}`;
}


/**
 * One post in a feed: author, gym, the lift and its rank change for a record post, the text and
 * photo, and like and comment buttons. The author can delete it after confirming.
 */
export function PostCard({ post, unit, linkToPost = true, onDeleted }: PostCardProps) {
  const { colors, spacing, radius } = useTheme();
  const toggleLike = useToggleLike();
  const remove = useDeletePost();
  const [confirming, setConfirming] = useState(false);
  const name = post.author.displayName ?? post.author.username;
  const record = post.record;
  const openPost = () => router.push({ pathname: '/posts/[id]', params: { id: post.id } });

  return (
    <View style={[styles.card, { borderColor: colors.border, borderRadius: radius.md, padding: spacing.md, gap: spacing.sm, backgroundColor: colors.surface }]}>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={`Open ${name}'s profile`}
        onPress={() => router.push({ pathname: '/users/[username]', params: { username: post.author.username } })}
        style={[styles.row, { gap: spacing.sm }]}
      >
        <Avatar url={post.author.avatarUrl} name={name} size={40} />
        <View style={styles.grow}>
          <Text style={{ color: colors.text, fontWeight: '700', fontSize: 16 }}>{name}</Text>
          <Text style={{ color: colors.textMuted, fontSize: 13 }}>
            {[timeAgo(post.createdAt), post.gym?.name, post.audience === 'FOLLOWERS' ? 'Followers only' : null]
              .filter(Boolean)
              .join(' · ')}
          </Text>
        </View>
      </Pressable>

      {record ? (
        <View style={{ gap: spacing.xs }}>
          <Text style={{ color: colors.text, fontSize: 18, fontWeight: '700' }}>
            {BOARD_LABELS[record.liftType]} {formatWeight(record.weightKg, unit)} × {record.reps}
          </Text>
          <Text style={{ color: colors.textMuted }}>
            Estimated one-rep max {formatWeight(record.e1rmKg, unit)}
            {record.tier === 'VERIFIED' ? ' · ✓ Verified' : ' · Unverified'}
          </Text>
          {rankChangeText(record.oldRank, record.newRank) ? (
            <Text style={{ color: colors.primary, fontWeight: '700' }}>
              {rankChangeText(record.oldRank, record.newRank)}
              {post.gym ? ` at ${post.gym.name}` : ''}
            </Text>
          ) : null}
        </View>
      ) : null}

      {post.body ? <Text style={{ color: colors.text, fontSize: 16 }}>{post.body}</Text> : null}
      {post.photoUrl ? (
        <Image
          accessibilityLabel={`Photo posted by ${name}`}
          source={{ uri: absoluteUrl(post.photoUrl) }}
          style={[styles.photo, { borderRadius: radius.sm, backgroundColor: colors.border }]}
          resizeMode="cover"
        />
      ) : null}

      <View style={[styles.row, { gap: spacing.lg }]}>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={post.likedByMe ? 'Unlike' : 'Like'}
          accessibilityState={{ selected: post.likedByMe }}
          onPress={() => toggleLike.mutate({ id: post.id, liked: !post.likedByMe })}
          hitSlop={8}
        >
          <Text style={{ color: post.likedByMe ? colors.primary : colors.textMuted, fontWeight: '600' }}>
            {post.likedByMe ? '♥' : '♡'} {post.likeCount}
          </Text>
        </Pressable>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={`${post.commentCount} comments`}
          onPress={linkToPost ? openPost : undefined}
          disabled={!linkToPost}
          hitSlop={8}
        >
          <Text style={{ color: colors.textMuted, fontWeight: '600' }}>💬 {post.commentCount}</Text>
        </Pressable>
        {post.isMine ? (
          confirming ? (
            <View style={[styles.row, { gap: spacing.md }]}>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Confirm delete post"
                onPress={() => remove.mutate(post.id, { onSuccess: () => onDeleted?.() })}
                hitSlop={8}
              >
                <Text style={{ color: colors.danger, fontWeight: '600' }}>{remove.isPending ? 'Deleting…' : 'Delete for good'}</Text>
              </Pressable>
              <Pressable accessibilityRole="button" accessibilityLabel="Keep post" onPress={() => setConfirming(false)} hitSlop={8}>
                <Text style={{ color: colors.primary }}>Keep</Text>
              </Pressable>
            </View>
          ) : (
            <Pressable accessibilityRole="button" accessibilityLabel="Delete post" onPress={() => setConfirming(true)} hitSlop={8}>
              <Text style={{ color: colors.textMuted }}>Delete</Text>
            </Pressable>
          )
        ) : (
          <ReportLink targetType="POST" targetId={post.id} accessibilityLabel={`Report post by ${name}`} fontSize={14} />
        )}
      </View>
      {toggleLike.isError ? <Text style={{ color: colors.danger, fontSize: 13 }}>{submitMessage(toggleLike.error)}</Text> : null}
      {remove.isError ? <Text style={{ color: colors.danger, fontSize: 13 }}>{submitMessage(remove.error)}</Text> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  card: { borderWidth: 1 },
  row: { flexDirection: 'row', alignItems: 'center' },
  grow: { flex: 1 },
  photo: { width: '100%', aspectRatio: 4 / 3 },
});
