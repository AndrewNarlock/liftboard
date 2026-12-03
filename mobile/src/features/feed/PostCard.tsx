import { router } from 'expo-router';
import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import type { Post } from '@/api/schema';
import { Avatar } from '@/components/Avatar';
import { Icon } from '@/components/Icon';
import { timeAgo } from '@/lib/dates';
import { submitMessage } from '@/lib/forms';
import { formatWeight, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { BOARD_LABELS, ordinal } from '../leaderboard/labels';
import { LiftDisc } from '../leaderboard/LiftPicker';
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
 * One post in a feed: author, time and gym, the lift and its rank change for a record post (tinted
 * with the lift's plate color), the text, and like and comment buttons. The author can delete it
 * after confirming.
 */
export function PostCard({ post, unit, linkToPost = true, onDeleted }: PostCardProps) {
  const { colors, plates } = useTheme();
  const toggleLike = useToggleLike();
  const remove = useDeletePost();
  const [confirming, setConfirming] = useState(false);
  const name = post.author.displayName ?? post.author.username;
  const record = post.record;
  const openPost = () => router.push({ pathname: '/posts/[id]', params: { id: post.id } });
  const place = [post.gym?.name, post.audience === 'FOLLOWERS' ? 'Followers only' : null].filter(Boolean).join(', ');
  const rankChange = record ? rankChangeText(record.oldRank, record.newRank) : null;

  return (
    <View style={[styles.post, { borderBottomColor: colors.divider }]}>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={`Open ${name}'s profile`}
        onPress={() => router.push({ pathname: '/users/[username]', params: { username: post.author.username } })}
        style={styles.author}
      >
        <Avatar url={post.author.avatarUrl} name={name} size={40} />
        <View style={styles.grow}>
          <View style={styles.nameLine}>
            <Text numberOfLines={1} style={[styles.name, { color: colors.text }]}>
              {name}
            </Text>
            <Text style={[styles.meta, { color: colors.textMuted }]}>{timeAgo(post.createdAt)}</Text>
          </View>
          {place ? (
            <Text numberOfLines={1} style={[styles.meta, { color: colors.textMuted }]}>
              {place}
            </Text>
          ) : null}
        </View>
      </Pressable>

      {record ? (
        <View style={[styles.record, { backgroundColor: plates[record.liftType].tint }]}>
          <LiftDisc lift={record.liftType} size={36} />
          <View style={styles.grow}>
            <Text style={[styles.lift, { color: colors.text }]}>
              {BOARD_LABELS[record.liftType]} {formatWeight(record.weightKg, unit)} × {record.reps}
            </Text>
            <Text style={[styles.meta, { color: plates[record.liftType].onTint }]}>
              {record.reps > 1 ? `Estimated max ${formatWeight(record.e1rmKg, unit)}, ` : ''}
              {record.tier === 'VERIFIED' ? '✓ verified' : 'unverified'}
            </Text>
            {rankChange ? (
              <Text style={[styles.rankChange, { color: colors.text }]}>
                {rankChange}
                {post.gym ? ` at ${post.gym.name}` : ''}
              </Text>
            ) : null}
          </View>
        </View>
      ) : null}

      {post.body ? <Text style={[styles.body, { color: colors.text }]}>{post.body}</Text> : null}

      <View style={styles.actions}>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={post.likedByMe ? 'Unlike' : 'Like'}
          accessibilityState={{ selected: post.likedByMe }}
          onPress={() => toggleLike.mutate({ id: post.id, liked: !post.likedByMe })}
          hitSlop={8}
          style={styles.action}
        >
          <Icon name={post.likedByMe ? 'heart-filled' : 'heart'} color={post.likedByMe ? plates.DEADLIFT.color : colors.textMuted} size={20} />
          <Text style={[styles.count, { color: post.likedByMe ? colors.text : colors.textMuted }]}>{post.likeCount}</Text>
        </Pressable>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={`${post.commentCount} comments`}
          onPress={linkToPost ? openPost : undefined}
          disabled={!linkToPost}
          hitSlop={8}
          style={styles.action}
        >
          <Icon name="comment" color={colors.textMuted} size={20} />
          <Text style={[styles.count, { color: colors.textMuted }]}>{post.commentCount}</Text>
        </Pressable>
        <View style={styles.grow} />
        {post.isMine ? (
          confirming ? (
            <View style={styles.confirm}>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Confirm delete post"
                onPress={() => remove.mutate(post.id, { onSuccess: () => onDeleted?.() })}
                hitSlop={8}
              >
                <Text style={[styles.link, { color: colors.danger }]}>{remove.isPending ? 'Deleting…' : 'Delete for good'}</Text>
              </Pressable>
              <Pressable accessibilityRole="button" accessibilityLabel="Keep post" onPress={() => setConfirming(false)} hitSlop={8}>
                <Text style={[styles.link, { color: colors.text }]}>Keep</Text>
              </Pressable>
            </View>
          ) : (
            <Pressable accessibilityRole="button" accessibilityLabel="Delete post" onPress={() => setConfirming(true)} hitSlop={8}>
              <Text style={[styles.link, { color: colors.textMuted }]}>Delete</Text>
            </Pressable>
          )
        ) : (
          <ReportLink targetType="POST" targetId={post.id} accessibilityLabel={`Report post by ${name}`} fontSize={14} />
        )}
      </View>
      {toggleLike.isError ? <Text style={[styles.meta, { color: colors.danger }]}>{submitMessage(toggleLike.error)}</Text> : null}
      {remove.isError ? <Text style={[styles.meta, { color: colors.danger }]}>{submitMessage(remove.error)}</Text> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  post: { gap: 12, paddingVertical: 16, borderBottomWidth: StyleSheet.hairlineWidth },
  author: { flexDirection: 'row', alignItems: 'center', gap: 12 },
  grow: { flex: 1, minWidth: 0 },
  nameLine: { flexDirection: 'row', alignItems: 'baseline', gap: 8 },
  name: { flexShrink: 1, fontSize: 16, fontWeight: '700' },
  meta: { fontSize: 13, lineHeight: 18 },
  record: { flexDirection: 'row', alignItems: 'flex-start', gap: 12, borderRadius: 18, padding: 14 },
  lift: { fontSize: 17, fontWeight: '700' },
  rankChange: { fontSize: 15, fontWeight: '700', marginTop: 4 },
  body: { fontSize: 16, lineHeight: 22 },
  actions: { flexDirection: 'row', alignItems: 'center', gap: 20 },
  action: { flexDirection: 'row', alignItems: 'center', gap: 6, minHeight: 36 },
  count: { fontSize: 15, fontWeight: '600' },
  confirm: { flexDirection: 'row', gap: 16 },
  link: { fontSize: 14, fontWeight: '600' },
});
