import { router } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import type { Comment } from '@/api/schema';
import { Avatar } from '@/components/Avatar';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { timeAgo } from '@/lib/dates';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { useMyProfile } from '../profile/useMyProfile';
import { ReportLink } from '../safety/ReportLink';

import { PostCard } from './PostCard';
import { useComments, useCreateComment, useDeleteComment, usePost } from './useFeed';

/** The longest comment the server accepts. */
export const MAX_COMMENT = 1000;

/** Props for {@link PostDetailScreen}. */
export interface PostDetailScreenProps {
  readonly postId: string;
}

/** One post with its comments, oldest first, and a box to add one. */
export function PostDetailScreen({ postId }: PostDetailScreenProps) {
  const { colors, spacing } = useTheme();
  const me = useMyProfile();
  const post = usePost(postId);
  const comments = useComments(postId);
  const addComment = useCreateComment(postId);
  const [text, setText] = useState('');
  const list = comments.data?.pages.flatMap((page) => page.comments) ?? [];

  if (post.isPending) {
    return (
      <Screen>
        <ActivityIndicator accessibilityLabel="Loading post" color={colors.primary} />
      </Screen>
    );
  }
  if (post.isError || !post.data) {
    return (
      <Screen title="Post">
        <FormMessage message={post.error?.status === 404 ? 'This post is not available.' : submitMessage(post.error)} />
        {post.error?.status === 404 ? null : <PrimaryButton label="Try again" onPress={() => void post.refetch()} />}
      </Screen>
    );
  }

  const trimmed = text.trim();
  const tooLong = trimmed.length > MAX_COMMENT;
  const send = () =>
    addComment.mutate(trimmed, {
      onSuccess: () => setText(''),
    });

  return (
    <Screen>
      <PostCard post={post.data} unit={me.data?.unitPreference ?? 'KG'} linkToPost={false} onDeleted={() => router.back()} />
      <Text accessibilityRole="header" style={[styles.heading, { color: colors.text }]}>
        Comments
      </Text>
      {comments.isPending ? <ActivityIndicator accessibilityLabel="Loading comments" color={colors.primary} /> : null}
      {comments.isError ? <FormMessage message={submitMessage(comments.error)} /> : null}
      {comments.isSuccess && list.length === 0 ? <Text style={{ color: colors.textMuted }}>No comments yet.</Text> : null}
      {list.map((comment) => (
        <CommentRow key={comment.id} comment={comment} postId={postId} myUsername={me.data?.username} />
      ))}
      {comments.hasNextPage ? (
        <PrimaryButton label="Show more comments" variant="secondary" loading={comments.isFetchingNextPage} onPress={() => void comments.fetchNextPage()} />
      ) : null}
      <View style={{ gap: spacing.sm }}>
        <TextField
          label="Add a comment"
          value={text}
          onChangeText={setText}
          multiline
          maxLength={MAX_COMMENT + 100}
          error={tooLong ? `At most ${MAX_COMMENT} characters` : undefined}
        />
        <FormMessage message={addComment.isError ? submitMessage(addComment.error) : null} />
        <PrimaryButton label="Comment" onPress={send} disabled={trimmed.length === 0 || tooLong} loading={addComment.isPending} />
      </View>
    </Screen>
  );
}

function CommentRow({
  comment,
  postId,
  myUsername,
}: {
  readonly comment: Comment;
  readonly postId: string;
  readonly myUsername?: string;
}) {
  const { colors, spacing } = useTheme();
  const remove = useDeleteComment(postId);
  const name = comment.author.displayName ?? comment.author.username;
  return (
    <View style={[styles.row, { gap: spacing.sm }]}>
      <Avatar url={comment.author.avatarUrl} name={name} size={32} />
      <View style={styles.grow}>
        <Text style={{ color: colors.text }}>
          <Text
            accessibilityRole="link"
            onPress={() => router.push({ pathname: '/users/[username]', params: { username: comment.author.username } })}
            style={{ fontWeight: '700' }}
          >
            {name}
          </Text>
          {'  '}
          {comment.body}
        </Text>
        <View style={[styles.row, { gap: spacing.md }]}>
          <Text style={{ color: colors.textMuted, fontSize: 12 }}>{timeAgo(comment.createdAt)}</Text>
          {comment.canDelete ? (
            <Pressable accessibilityRole="button" accessibilityLabel={`Delete comment by ${name}`} onPress={() => remove.mutate(comment.id)} hitSlop={8}>
              <Text style={{ color: colors.textMuted, fontSize: 12 }}>{remove.isPending ? 'Deleting…' : 'Delete'}</Text>
            </Pressable>
          ) : null}
          {myUsername !== undefined && comment.author.username !== myUsername ? (
            <ReportLink targetType="COMMENT" targetId={comment.id} accessibilityLabel={`Report comment by ${name}`} fontSize={12} />
          ) : null}
        </View>
        {remove.isError ? <Text style={{ color: colors.danger, fontSize: 12 }}>{submitMessage(remove.error)}</Text> : null}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  heading: { fontSize: 18, fontWeight: '700' },
  row: { flexDirection: 'row', alignItems: 'flex-start' },
  grow: { flex: 1 },
});
