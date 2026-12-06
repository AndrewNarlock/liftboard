import { fireEvent, screen, waitFor } from '@testing-library/react-native';
import { router } from 'expo-router';

import type { Notification } from '@/api/schema';
import { mockApi, requestTo, requestsOf } from '@/test/api';
import { jsonResponse, renderWithProviders } from '@/test/render';

import { notificationTarget, notificationText, SETTING_LABELS } from './notificationText';
import { NotificationSettingsScreen } from './NotificationSettingsScreen';
import { NotificationsScreen } from './NotificationsScreen';

const SAM = { username: 'sam_lifts', displayName: 'Sam' };

function notification(id: string, overrides: Partial<Notification> = {}): Notification {
  return {
    id,
    type: 'LIKE',
    actor: SAM,
    postId: 'p1',
    createdAt: new Date(Date.now() - 5 * 60_000).toISOString(),
    read: false,
    ...overrides,
  } as Notification;
}

beforeEach(() => {
  jest.clearAllMocks();
});

describe('notificationText', () => {
  it('writes a sentence for every type', () => {
    expect(notificationText(notification('1'))).toBe('Sam liked your post');
    expect(notificationText(notification('2', { type: 'COMMENT', commentPreview: 'Huge!' }))).toBe('Sam commented: Huge!');
    expect(notificationText(notification('3', { type: 'COMMENT' }))).toBe('Sam commented on your post');
    expect(notificationText(notification('4', { type: 'NEW_FOLLOWER' }))).toBe('Sam started following you');
    expect(notificationText(notification('5', { type: 'FOLLOW_REQUEST' }))).toBe('Sam asked to follow you');
    expect(notificationText(notification('6', { type: 'FOLLOW_ACCEPTED' }))).toBe('Sam accepted your follow request');
    expect(
      notificationText(notification('7', { type: 'PASSED_ON_BOARD', liftType: 'SQUAT', gymName: 'Iron Temple', gymId: 'g1' })),
    ).toBe('Sam passed you on the squat board at Iron Temple');
    expect(notificationText(notification('8', { type: 'PASSED_ON_BOARD', actor: undefined }))).toBe(
      'Someone passed you on the lift board',
    );
    expect(notificationText(notification('9', { type: 'CONTENT_REMOVED', actor: undefined, contentKind: 'LIFT' }))).toBe(
      'A moderator removed your lift for breaking the community rules',
    );
    expect(notificationText(notification('10', { type: 'NEW_FOLLOWER', actor: { username: 'kim_1' } }))).toBe(
      'kim_1 started following you',
    );
    expect(
      notificationText(
        notification('11', { type: 'ACHIEVEMENT', actor: undefined, achievementKey: 'first_rep', achievementName: 'First Rep' }),
      ),
    ).toBe('You earned the First Rep badge');
  });

  it('knows where each one leads', () => {
    expect(notificationTarget(notification('1'))).toEqual({ pathname: '/posts/[id]', params: { id: 'p1' } });
    expect(notificationTarget(notification('2', { type: 'NEW_FOLLOWER' }))).toEqual({
      pathname: '/users/[username]',
      params: { username: 'sam_lifts' },
    });
    expect(notificationTarget(notification('3', { type: 'FOLLOW_REQUEST' }))).toEqual({
      pathname: '/people/[kind]',
      params: { kind: 'requests' },
    });
    expect(notificationTarget(notification('4', { type: 'PASSED_ON_BOARD', gymId: 'g1' }))).toEqual({
      pathname: '/gyms/[id]',
      params: { id: 'g1' },
    });
    expect(notificationTarget(notification('5', { type: 'CONTENT_REMOVED', actor: undefined }))).toBeNull();
    expect(notificationTarget(notification('6', { type: 'LIKE', postId: undefined }))).toBeNull();
    expect(notificationTarget(notification('7', { type: 'ACHIEVEMENT', actor: undefined }))).toEqual({
      pathname: '/achievements',
    });
  });

  it('labels every push switch but moderation notices', () => {
    expect(Object.keys(SETTING_LABELS)).toHaveLength(7);
    expect(Object.keys(SETTING_LABELS)).toContain('ACHIEVEMENT');
    expect(Object.keys(SETTING_LABELS)).not.toContain('CONTENT_REMOVED');
  });
});

describe('NotificationsScreen', () => {
  it('lists notifications, marks them read, and opens what one is about', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/notifications': {
        items: [notification('n1'), notification('n2', { type: 'NEW_FOLLOWER', read: true })],
        unreadCount: 1,
      },
      'POST /api/v1/notifications/read': () => new Response(null, { status: 204 }),
    });
    await renderWithProviders(<NotificationsScreen />);

    expect(await screen.findByText('Sam liked your post')).toBeOnTheScreen();
    expect(screen.getByText('Sam started following you')).toBeOnTheScreen();
    await waitFor(() => expect(requestTo(fetchMock, 'POST', '/api/v1/notifications/read')).toBeDefined());

    await fireEvent.press(screen.getByRole('button', { name: /^New\. Sam liked your post/ }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/posts/[id]', params: { id: 'p1' } });

    await fireEvent.press(screen.getByRole('button', { name: 'Notification settings' }));
    expect(router.push).toHaveBeenCalledWith('/notification-settings');
  });

  it('does not mark anything read when nothing is new, and loads older pages', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/notifications': (request: Request) =>
        new URL(request.url).searchParams.get('cursor') === 'c1'
          ? jsonResponse(200, { items: [notification('old', { type: 'FOLLOW_ACCEPTED', read: true })], unreadCount: 0 })
          : jsonResponse(200, { items: [notification('n1', { read: true })], nextCursor: 'c1', unreadCount: 0 }),
    });
    await renderWithProviders(<NotificationsScreen />);
    await screen.findByText('Sam liked your post');

    await fireEvent.press(screen.getByRole('button', { name: 'Show older' }));

    expect(await screen.findByText('Sam accepted your follow request')).toBeOnTheScreen();
    expect(requestsOf(fetchMock)).not.toContain('POST /api/v1/notifications/read');
  });

  it('clears the tab bar count when something new arrived after the list was loaded', async () => {
    let inboxCalls = 0;
    const fetchMock = mockApi({
      'GET /api/v1/notifications/unread-count': { count: 1 },
      'GET /api/v1/notifications': () => {
        inboxCalls += 1;
        return jsonResponse(200, { items: [notification('n1', { read: true })], unreadCount: 0 });
      },
      'POST /api/v1/notifications/read': () => new Response(null, { status: 204 }),
    });
    await renderWithProviders(<NotificationsScreen />);

    await waitFor(() => expect(requestTo(fetchMock, 'POST', '/api/v1/notifications/read')).toBeDefined());
    expect(inboxCalls).toBeGreaterThanOrEqual(2);
  });

  it('explains an empty list', async () => {
    mockApi({ 'GET /api/v1/notifications': { items: [], unreadCount: 0 } });
    await renderWithProviders(<NotificationsScreen />);
    expect(await screen.findByText(/Nothing yet/)).toBeOnTheScreen();
  });

  it('offers a retry when loading fails', async () => {
    let calls = 0;
    mockApi({
      'GET /api/v1/notifications': () => {
        calls += 1;
        return calls === 1
          ? jsonResponse(500, { code: 'INTERNAL_ERROR', status: 500, detail: 'boom' })
          : jsonResponse(200, { items: [notification('n1', { read: true })], unreadCount: 0 });
      },
    });
    await renderWithProviders(<NotificationsScreen />);
    expect(await screen.findByText(/Something went wrong on our side/)).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Try again' }));

    expect(await screen.findByText('Sam liked your post')).toBeOnTheScreen();
  });

  it('a moderation notice opens nothing', async () => {
    mockApi({
      'GET /api/v1/notifications': {
        items: [notification('n1', { type: 'CONTENT_REMOVED', actor: undefined, contentKind: 'POST', read: true })],
        unreadCount: 0,
      },
    });
    await renderWithProviders(<NotificationsScreen />);
    expect(await screen.findByText(/A moderator removed your post/)).toBeOnTheScreen();
    expect(screen.queryByRole('button', { name: /A moderator removed/ })).toBeNull();
  });
});

describe('NotificationSettingsScreen', () => {
  const SETTINGS = {
    settings: [
      { type: 'LIKE', push: true },
      { type: 'COMMENT', push: true },
      { type: 'NEW_FOLLOWER', push: false },
      { type: 'FOLLOW_REQUEST', push: true },
      { type: 'FOLLOW_ACCEPTED', push: true },
      { type: 'PASSED_ON_BOARD', push: true },
    ],
  };

  it('shows one switch per type and saves a change', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/notifications/settings': SETTINGS,
      'PUT /api/v1/notifications/settings': {
        settings: SETTINGS.settings.map((s) => (s.type === 'LIKE' ? { ...s, push: false } : s)),
      },
    });
    await renderWithProviders(<NotificationSettingsScreen />);

    const likes = await screen.findByRole('switch', { name: 'Likes on my posts' });
    expect(likes).toHaveProp('value', true);
    expect(screen.getByRole('switch', { name: 'New followers' })).toHaveProp('value', false);
    expect(screen.getAllByRole('switch')).toHaveLength(6);

    await fireEvent(likes, 'valueChange', false);

    await waitFor(() => expect(screen.getByRole('switch', { name: 'Likes on my posts' })).toHaveProp('value', false));
    const sent = await requestTo(fetchMock, 'PUT', '/api/v1/notifications/settings')!.json();
    expect(sent).toEqual({ settings: [{ type: 'LIKE', push: false }] });
  });

  it('shows an error when the switches cannot load', async () => {
    mockApi({
      'GET /api/v1/notifications/settings': () => jsonResponse(503, { code: 'SERVICE_UNAVAILABLE', status: 503, detail: 'down' }),
    });
    await renderWithProviders(<NotificationSettingsScreen />);
    expect(await screen.findByText(/Something went wrong on our side/)).toBeOnTheScreen();
  });
});
