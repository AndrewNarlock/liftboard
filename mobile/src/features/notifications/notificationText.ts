import type { Notification } from '@/api/schema';

import { BOARD_LABELS } from '../leaderboard/labels';

import type { NotificationType } from './notificationsApi';

/** The push switches in the words the settings screen shows, in order. */
export const SETTING_LABELS: Readonly<Record<Exclude<NotificationType, 'CONTENT_REMOVED'>, string>> = {
  LIKE: 'Likes on my posts',
  COMMENT: 'Comments on my posts',
  NEW_FOLLOWER: 'New followers',
  FOLLOW_REQUEST: 'Follow requests',
  FOLLOW_ACCEPTED: 'Accepted follow requests',
  PASSED_ON_BOARD: 'Someone passes me on a gym board',
  ACHIEVEMENT: 'I earn a badge',
};

const REMOVED: Record<NonNullable<Notification['contentKind']>, string> = {
  POST: 'post',
  COMMENT: 'comment',
  LIFT: 'lift',
  PROFILE: 'profile name, bio and photo',
};

/**
 * Writes a notification as a sentence, for example "Sam liked your post".
 *
 * @param notification the notification
 * @returns the sentence
 */
export function notificationText(notification: Notification): string {
  const actor = notification.actor ? (notification.actor.displayName ?? notification.actor.username) : 'Someone';
  switch (notification.type) {
    case 'LIKE':
      return `${actor} liked your post`;
    case 'COMMENT':
      return notification.commentPreview ? `${actor} commented: ${notification.commentPreview}` : `${actor} commented on your post`;
    case 'NEW_FOLLOWER':
      return `${actor} started following you`;
    case 'FOLLOW_REQUEST':
      return `${actor} asked to follow you`;
    case 'FOLLOW_ACCEPTED':
      return `${actor} accepted your follow request`;
    case 'PASSED_ON_BOARD': {
      const lift = notification.liftType ? BOARD_LABELS[notification.liftType].toLowerCase() : 'lift';
      const gym = notification.gymName ? ` at ${notification.gymName}` : '';
      return `${actor} passed you on the ${lift} board${gym}`;
    }
    case 'CONTENT_REMOVED':
      return `A moderator removed your ${notification.contentKind ? REMOVED[notification.contentKind] : 'post'} for breaking the community rules`;
    case 'ACHIEVEMENT':
      return `You earned the ${notification.achievementName ?? 'new'} badge`;
  }
}

/** Where tapping a notification goes. */
export type NotificationTarget =
  | { readonly pathname: '/posts/[id]'; readonly params: { readonly id: string } }
  | { readonly pathname: '/users/[username]'; readonly params: { readonly username: string } }
  | { readonly pathname: '/gyms/[id]'; readonly params: { readonly id: string } }
  | { readonly pathname: '/people/[kind]'; readonly params: { readonly kind: 'requests' } }
  | { readonly pathname: '/achievements' }
  | null;

/**
 * Decides where tapping a notification goes: the post for likes and comments, the person for
 * follows, the gym for a pass, your achievements for a badge, and nowhere for moderation notices.
 *
 * @param notification the notification
 */
export function notificationTarget(notification: Notification): NotificationTarget {
  switch (notification.type) {
    case 'LIKE':
    case 'COMMENT':
      return notification.postId ? { pathname: '/posts/[id]', params: { id: notification.postId } } : null;
    case 'FOLLOW_REQUEST':
      return { pathname: '/people/[kind]', params: { kind: 'requests' } };
    case 'NEW_FOLLOWER':
    case 'FOLLOW_ACCEPTED':
      return notification.actor ? { pathname: '/users/[username]', params: { username: notification.actor.username } } : null;
    case 'PASSED_ON_BOARD':
      return notification.gymId ? { pathname: '/gyms/[id]', params: { id: notification.gymId } } : null;
    case 'CONTENT_REMOVED':
      return null;
    case 'ACHIEVEMENT':
      return { pathname: '/achievements' };
  }
}
