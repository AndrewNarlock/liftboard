import { callApiAs, callApiNoContent } from '@/api/call';
import { api, type ApiClient } from '@/api/client';
import type {
  NotificationPage,
  NotificationSetting,
  NotificationSettings,
  PushDeviceRequest,
  UnreadNotificationCount,
} from '@/api/schema';

/** Calls to the notification endpoints. Every function throws `ApiFailure` on failure. */

/** A notification type. */
export type NotificationType = NotificationSetting['type'];

/**
 * One page of the signed-in user's notifications, newest first.
 *
 * @param cursor the previous page's `nextCursor`
 */
export function getNotifications(cursor?: string, client: ApiClient = api): Promise<NotificationPage> {
  return callApiAs<NotificationPage>(
    client.GET('/api/v1/notifications', { params: { query: cursor ? { cursor } : {} } }),
  );
}

/** How many notifications the user has not seen, for the badge. */
export function getUnreadCount(client: ApiClient = api): Promise<UnreadNotificationCount> {
  return callApiAs<UnreadNotificationCount>(client.GET('/api/v1/notifications/unread-count'));
}

/** Marks every notification read. */
export function markAllRead(client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.POST('/api/v1/notifications/read'));
}

/** The push switches, one per type. */
export function getNotificationSettings(client: ApiClient = api): Promise<NotificationSettings> {
  return callApiAs<NotificationSettings>(client.GET('/api/v1/notifications/settings'));
}

/**
 * Changes some push switches.
 *
 * @param settings the types to change
 * @returns every switch afterwards
 */
export function updateNotificationSettings(
  settings: readonly NotificationSetting[],
  client: ApiClient = api,
): Promise<NotificationSettings> {
  return callApiAs<NotificationSettings>(
    client.PUT('/api/v1/notifications/settings', { body: { settings: [...settings] } }),
  );
}

/** Registers this device's Expo push token with the server. */
export function registerPushDevice(body: PushDeviceRequest, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.POST('/api/v1/notifications/devices', { body }));
}

/** Stops pushes to this device. */
export function unregisterPushDevice(token: string, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.DELETE('/api/v1/notifications/devices', { params: { query: { token } } }));
}
