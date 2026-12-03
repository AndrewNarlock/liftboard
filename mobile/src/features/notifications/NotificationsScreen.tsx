import { router } from 'expo-router';
import { useEffect } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import type { Notification } from '@/api/schema';
import { Avatar } from '@/components/Avatar';
import { FormMessage } from '@/components/FormMessage';
import { IconButton } from '@/components/IconButton';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { timeAgo } from '@/lib/dates';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { notificationTarget, notificationText } from './notificationText';
import { useMarkAllRead, useNotificationInbox } from './useNotifications';

/**
 * The Inbox: the signed-in user's notifications, newest first (docs/PLAN.md sections 5.3 and 14.7).
 * Opening the screen marks them read; unread ones keep a dot until the next visit. Tapping one opens
 * the post, person or gym it is about. Pull down to refresh.
 */
export function NotificationsScreen() {
  const { colors } = useTheme();
  const inbox = useNotificationInbox();
  const markRead = useMarkAllRead();
  const items = inbox.data?.pages.flatMap((page) => page.items) ?? [];
  const unread = inbox.data?.pages[0]?.unreadCount ?? 0;

  // Seeing the list counts as reading it. The dots stay for this visit, so the user sees what is new.
  const { mutate } = markRead;
  useEffect(() => {
    if (unread > 0) {
      mutate();
    }
  }, [unread, mutate]);

  return (
    <Screen
      title="Inbox"
      edges={['top', 'left', 'right']}
      onRefresh={inbox.isSuccess ? () => void inbox.refetch() : undefined}
      refreshing={inbox.isRefetching && !inbox.isFetchingNextPage}
      actions={<IconButton icon="settings" label="Notification settings" onPress={() => router.push('/notification-settings')} />}
    >
      {inbox.isPending ? <ActivityIndicator accessibilityLabel="Loading notifications" color={colors.text} /> : null}
      {inbox.isError ? (
        <>
          <FormMessage message={submitMessage(inbox.error)} />
          <PrimaryButton label="Try again" variant="secondary" onPress={() => void inbox.refetch()} />
        </>
      ) : null}
      {inbox.isSuccess && items.length === 0 ? (
        <Text style={[styles.empty, { color: colors.textMuted }]}>
          Nothing yet. Likes, comments, new followers and people passing you on gym boards show up here.
        </Text>
      ) : null}
      {items.length > 0 ? (
        <View>
          {items.map((item) => (
            <NotificationRow key={item.id} notification={item} />
          ))}
        </View>
      ) : null}
      {inbox.hasNextPage ? (
        <PrimaryButton label="Show older" variant="secondary" size="sm" loading={inbox.isFetchingNextPage} onPress={() => void inbox.fetchNextPage()} />
      ) : null}
    </Screen>
  );
}

function NotificationRow({ notification }: { readonly notification: Notification }) {
  const { colors } = useTheme();
  const text = notificationText(notification);
  const target = notificationTarget(notification);
  const name = notification.actor ? (notification.actor.displayName ?? notification.actor.username) : 'LiftBoard';
  return (
    <Pressable
      accessibilityRole={target ? 'button' : 'text'}
      accessibilityLabel={`${notification.read ? '' : 'New. '}${text}, ${timeAgo(notification.createdAt)}`}
      onPress={target ? () => router.push(target) : undefined}
      style={({ pressed }) => [styles.row, { borderBottomColor: colors.divider, opacity: pressed && target ? 0.7 : 1 }]}
    >
      <Avatar url={notification.actor?.avatarUrl} name={name} size={40} />
      <View style={styles.grow}>
        <Text style={[styles.text, { color: colors.text, fontWeight: notification.read ? '400' : '600' }]}>{text}</Text>
        <Text style={[styles.time, { color: colors.textMuted }]}>{timeAgo(notification.createdAt)}</Text>
      </View>
      {notification.read ? null : <View accessibilityElementsHidden style={[styles.dot, { backgroundColor: colors.primary }]} />}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 64, paddingVertical: 12, borderBottomWidth: StyleSheet.hairlineWidth },
  grow: { flex: 1 },
  text: { fontSize: 15, lineHeight: 21 },
  time: { fontSize: 13, marginTop: 2 },
  dot: { width: 10, height: 10, borderRadius: 5 },
  empty: { fontSize: 15, lineHeight: 21 },
});
