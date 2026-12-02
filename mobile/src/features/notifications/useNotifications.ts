import {
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
  type InfiniteData,
  type UseInfiniteQueryResult,
} from '@tanstack/react-query';

import type { ApiFailure } from '@/api/errors';
import type { NotificationPage, NotificationSetting, NotificationSettings } from '@/api/schema';

import {
  getNotifications,
  getNotificationSettings,
  getUnreadCount,
  markAllRead,
  updateNotificationSettings,
} from './notificationsApi';

/** Query keys for notifications. */
export const notificationKeys = {
  all: ['notifications'] as const,
  inbox: ['notifications', 'inbox'] as const,
  unread: ['notifications', 'unread'] as const,
  settings: ['notifications', 'settings'] as const,
};

/** The inbox, newest first, a page at a time. */
export function useNotificationInbox(): UseInfiniteQueryResult<InfiniteData<NotificationPage>, ApiFailure> {
  return useInfiniteQuery({
    queryKey: notificationKeys.inbox,
    queryFn: ({ pageParam }) => getNotifications(pageParam),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  });
}

/** The unread count for the badge. Checked again every minute while the app is open. */
export function useUnreadCount() {
  return useQuery({
    queryKey: notificationKeys.unread,
    queryFn: () => getUnreadCount(),
    refetchInterval: 60_000,
    select: (data) => data.count,
  });
}

/** Marks everything read and clears the badge at once. */
export function useMarkAllRead() {
  const queryClient = useQueryClient();
  return useMutation<void, ApiFailure, void>({
    mutationFn: () => markAllRead(),
    onSuccess: () => {
      queryClient.setQueryData(notificationKeys.unread, { count: 0 });
      void queryClient.invalidateQueries({ queryKey: notificationKeys.inbox });
    },
  });
}

/** The push switches. */
export function useNotificationSettings() {
  return useQuery<NotificationSettings, ApiFailure>({
    queryKey: notificationKeys.settings,
    queryFn: () => getNotificationSettings(),
  });
}

/** Changes one push switch; the screen shows the server's answer. */
export function useUpdateNotificationSetting() {
  const queryClient = useQueryClient();
  return useMutation<NotificationSettings, ApiFailure, NotificationSetting>({
    mutationFn: (setting) => updateNotificationSettings([setting]),
    onSuccess: (settings) => queryClient.setQueryData(notificationKeys.settings, settings),
  });
}
