import { fireEvent, screen, waitFor } from '@testing-library/react-native';
import { router } from 'expo-router';

import type { Relationship } from '@/api/schema';
import { mockApi, requestTo, requestsOf } from '@/test/api';
import { boardRow, EMPTY_LIFTS, EMPTY_POSTS, emptyStats, NO_RELATIONSHIP, publicProfile } from '@/test/fixtures';
import { jsonResponse, renderWithProviders } from '@/test/render';

import { BoardRowView } from '../leaderboard/BoardRowView';
import { PublicProfileScreen } from '../profile/PublicProfileScreen';

import { FollowCounts } from './FollowCounts';
import { PeopleListScreen } from './PeopleListScreen';
import { PeopleSearchScreen } from './PeopleSearchScreen';
import { parsePeopleListKind } from './routeParams';
import { getPeople } from './socialApi';
import { followButtonState } from './useSocial';

const ME = { id: 'u1', username: 'sam_lifts', unitPreference: 'KG' };
const person = (username: string, displayName?: string) => ({ username, displayName });

beforeEach(() => {
  jest.clearAllMocks();
});

function profileBackend(profile: unknown, extra: Record<string, unknown> = {}) {
  return mockApi({
    'GET /api/v1/users/me': ME,
    'GET /api/v1/users/kim/lift-stats': emptyStats('kim'),
    'GET /api/v1/users/kim/lifts': EMPTY_LIFTS,
    'GET /api/v1/users/kim/posts': EMPTY_POSTS,
    'GET /api/v1/users/kim': profile,
    ...extra,
  });
}

describe('followButtonState', () => {
  it('picks Follow, Follow back, Requested, Following or Friends', () => {
    expect(followButtonState(NO_RELATIONSHIP)).toBe('follow');
    expect(followButtonState({ ...NO_RELATIONSHIP, followedBy: 'ACCEPTED' })).toBe('followBack');
    expect(followButtonState({ ...NO_RELATIONSHIP, following: 'REQUESTED' })).toBe('requested');
    expect(followButtonState({ ...NO_RELATIONSHIP, following: 'ACCEPTED' })).toBe('following');
    expect(followButtonState({ following: 'ACCEPTED', followedBy: 'ACCEPTED', friends: true, blocking: false })).toBe('friends');
  });
});

describe('PublicProfileScreen social', () => {
  it('shows follow counts and follows a public lifter', async () => {
    let relationship: Relationship = NO_RELATIONSHIP;
    const fetchMock = profileBackend(() => jsonResponse(200, publicProfile('kim', { displayName: 'Kim', followersCount: 12, followingCount: 3, friendsCount: 2, relationship })), {
      'POST /api/v1/users/kim/follow': () => {
        relationship = { ...NO_RELATIONSHIP, following: 'ACCEPTED' };
        return jsonResponse(200, relationship);
      },
    });
    await renderWithProviders(<PublicProfileScreen username="kim" />);

    expect(await screen.findByRole('button', { name: '12 followers' })).toBeOnTheScreen();
    expect(screen.getByRole('button', { name: '3 following' })).toBeOnTheScreen();
    expect(screen.getByLabelText('2 friends')).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Follow' }));

    expect(await screen.findByRole('button', { name: 'Following' })).toBeOnTheScreen();
    expect(requestsOf(fetchMock)).toContain('POST /api/v1/users/kim/follow');

    await fireEvent.press(screen.getByRole('button', { name: '12 followers' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/people/[kind]', params: { kind: 'followers', username: 'kim' } });
  });

  it('asks to follow a private lifter and says the request is waiting', async () => {
    let relationship: Relationship = NO_RELATIONSHIP;
    profileBackend(() => jsonResponse(200, publicProfile('kim', { displayName: 'Kim', isPrivate: true, relationship })), {
      'POST /api/v1/users/kim/follow': () => {
        relationship = { ...NO_RELATIONSHIP, following: 'REQUESTED' };
        return jsonResponse(200, relationship);
      },
    });
    await renderWithProviders(<PublicProfileScreen username="kim" />);
    expect(await screen.findByText(/Follow to ask/)).toBeOnTheScreen();
    expect(screen.getByLabelText('0 followers')).toBeOnTheScreen();
    expect(screen.queryByRole('button', { name: '0 followers' })).toBeNull();

    await fireEvent.press(screen.getByRole('button', { name: 'Follow' }));

    expect(await screen.findByRole('button', { name: 'Requested' })).toBeOnTheScreen();
    expect(await screen.findByText(/Request sent/)).toBeOnTheScreen();
  });

  it('unfollows a friend, and shows when someone follows you', async () => {
    let relationship: Relationship = { following: 'ACCEPTED', followedBy: 'ACCEPTED', friends: true, blocking: false };
    const fetchMock = profileBackend(() => jsonResponse(200, publicProfile('kim', { displayName: 'Kim', relationship })), {
      'DELETE /api/v1/users/kim/follow': () => {
        relationship = { ...NO_RELATIONSHIP, followedBy: 'ACCEPTED' };
        return jsonResponse(200, relationship);
      },
    });
    await renderWithProviders(<PublicProfileScreen username="kim" />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Friends' }));

    expect(await screen.findByRole('button', { name: 'Follow back' })).toBeOnTheScreen();
    expect(screen.getByText('Follows you')).toBeOnTheScreen();
    expect(requestsOf(fetchMock)).toContain('DELETE /api/v1/users/kim/follow');
  });

  it('blocks after confirming, then leaves the profile', async () => {
    const fetchMock = profileBackend(publicProfile('kim', { displayName: 'Kim' }), {
      'POST /api/v1/users/kim/block': () => new Response(null, { status: 204 }),
    });
    await renderWithProviders(<PublicProfileScreen username="kim" />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Block Kim' }));
    expect(screen.getByText(/They are not told/)).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Cancel' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Block Kim' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Block' }));

    await waitFor(() => expect(router.back).toHaveBeenCalled());
    expect(requestsOf(fetchMock)).toContain('POST /api/v1/users/kim/block');
  });

  it('shows no follow or block on your own profile', async () => {
    profileBackend(publicProfile('kim', { displayName: 'Kim', isSelf: true }));
    await renderWithProviders(<PublicProfileScreen username="kim" />);
    expect(await screen.findByRole('header', { name: 'Kim' })).toBeOnTheScreen();
    expect(screen.queryByRole('button', { name: 'Follow' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Block Kim' })).toBeNull();
  });
});

describe('FollowCounts', () => {
  it('opens each list it is allowed to', async () => {
    await renderWithProviders(<FollowCounts username="sam_lifts" followers={1} following={2} friends={3} canOpen isSelf />);

    await fireEvent.press(screen.getByRole('button', { name: '2 following' }));
    await fireEvent.press(screen.getByRole('button', { name: '3 friends' }));

    expect(router.push).toHaveBeenCalledWith({ pathname: '/people/[kind]', params: { kind: 'following', username: 'sam_lifts' } });
    expect(router.push).toHaveBeenCalledWith({ pathname: '/people/[kind]', params: { kind: 'friends' } });
  });
});

describe('PeopleListScreen', () => {
  it('accepts and declines follow requests', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/users/me/follow-requests': { people: [person('ann', 'Ann'), person('bo')] },
      'POST /api/v1/users/me/follow-requests/ann/accept': () => new Response(null, { status: 204 }),
      'POST /api/v1/users/me/follow-requests/bo/decline': () => new Response(null, { status: 204 }),
    });
    await renderWithProviders(<PeopleListScreen kind="requests" />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Accept ann' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Decline bo' }));

    await waitFor(() =>
      expect(requestsOf(fetchMock)).toEqual(
        expect.arrayContaining(['POST /api/v1/users/me/follow-requests/ann/accept', 'POST /api/v1/users/me/follow-requests/bo/decline']),
      ),
    );
  });

  it('unblocks a blocked lifter, whose row does not open a profile', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/users/me/blocks': { people: [person('troll')] },
      'DELETE /api/v1/users/troll/block': () => new Response(null, { status: 204 }),
    });
    await renderWithProviders(<PeopleListScreen kind="blocked" />);

    expect(await screen.findByText('troll')).toBeOnTheScreen();
    expect(screen.queryByRole('button', { name: "Open troll's profile" })).toBeNull();
    await fireEvent.press(screen.getByRole('button', { name: 'Unblock troll' }));

    await waitFor(() => expect(requestsOf(fetchMock)).toContain('DELETE /api/v1/users/troll/block'));
  });

  it('lets you remove your own followers, page by page', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/users/sam_lifts/followers': (request: Request) =>
        new URL(request.url).searchParams.get('cursor') === 'n1'
          ? jsonResponse(200, { people: [person('cy')] })
          : jsonResponse(200, { people: [person('ann')], nextCursor: 'n1' }),
      'DELETE /api/v1/users/me/followers/ann': () => new Response(null, { status: 204 }),
    });
    await renderWithProviders(<PeopleListScreen kind="followers" username="sam_lifts" />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Show more' }));
    expect(await screen.findByText('cy')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Remove ann' }));
    await waitFor(() => expect(requestsOf(fetchMock)).toContain('DELETE /api/v1/users/me/followers/ann'));

    await fireEvent.press(screen.getByRole('button', { name: "Open cy's profile" }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/users/[username]', params: { username: 'cy' } });
  });

  it("does not offer remove on someone else's list, and explains a private one", async () => {
    mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/users/kim/following': { people: [person('ann')] },
      'GET /api/v1/users/zed/followers': () => jsonResponse(403, { code: 'FORBIDDEN', status: 403 }),
    });
    const view = await renderWithProviders(<PeopleListScreen kind="following" username="kim" />);
    expect(await screen.findByText('ann')).toBeOnTheScreen();
    expect(screen.queryByRole('button', { name: 'Remove ann' })).toBeNull();
    await view.unmount();

    await renderWithProviders(<PeopleListScreen kind="followers" username="zed" />);
    expect(await screen.findByText('This profile is private.')).toBeOnTheScreen();
  });

  it('says when a list is empty', async () => {
    mockApi({ 'GET /api/v1/users/me': ME, 'GET /api/v1/users/me/friends': { people: [] } });
    await renderWithProviders(<PeopleListScreen kind="friends" />);
    expect(await screen.findByText(/No friends yet/)).toBeOnTheScreen();
  });
});

describe('PeopleSearchScreen', () => {
  it('suggests lifters at your gyms, then searches as you type', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/users/suggestions': { suggestions: [{ lifter: person('ann', 'Ann'), liftsAtYourGyms: 1 }, { lifter: person('bo'), liftsAtYourGyms: 7 }] },
      'GET /api/v1/users/search': (request: Request) =>
        new URL(request.url).searchParams.get('q') === 'kim' ? jsonResponse(200, { people: [person('kim', 'Kim')] }) : jsonResponse(200, { people: [] }),
    });
    await renderWithProviders(<PeopleSearchScreen />);

    expect(await screen.findByText('1 lift at your gyms')).toBeOnTheScreen();
    expect(screen.getByText('7 lifts at your gyms')).toBeOnTheScreen();

    await fireEvent.changeText(screen.getByLabelText('Search by name'), 'kim');
    expect(await screen.findByText('Kim')).toBeOnTheScreen();
    expect(new URL(requestTo(fetchMock, 'GET', '/api/v1/users/search')!.url).searchParams.get('q')).toBe('kim');

    await fireEvent.changeText(screen.getByLabelText('Search by name'), 'zzz');
    expect(await screen.findByText(/No lifters found/)).toBeOnTheScreen();
  });

  it('explains empty suggestions', async () => {
    mockApi({ 'GET /api/v1/users/suggestions': { suggestions: [] } });
    await renderWithProviders(<PeopleSearchScreen />);
    expect(await screen.findByText(/Log lifts at a gym/)).toBeOnTheScreen();
  });
});

describe('boards and blocked lifters', () => {
  it('keeps a blocked lifter on the board but does not open their profile', async () => {
    await renderWithProviders(
      <BoardRowView row={boardRow(1, 'troll', { lifter: { username: 'troll', canOpenProfile: false } })} unit="KG" />,
    );
    await fireEvent.press(screen.getByLabelText(/1\. troll/));
    expect(router.push).not.toHaveBeenCalled();
  });
});

describe('people routes and calls', () => {
  it('reads the list kind from the route, defaulting to friends', () => {
    expect(parsePeopleListKind('blocked')).toBe('blocked');
    expect(parsePeopleListKind('nonsense')).toBe('friends');
    expect(parsePeopleListKind(undefined)).toBe('friends');
  });

  it('calls the right endpoint for each list', async () => {
    const fetchMock = mockApi({ '/api/v1/users/*/followers': { people: [] }, '/api/v1/users/me/friends': { people: [] } });
    await getPeople('followers', 'kim', 'c9');
    await getPeople('friends', undefined);
    const urls = fetchMock.mock.calls.map((call) => new URL((call[0] as Request).url));
    expect(urls[0]!.pathname).toBe('/api/v1/users/kim/followers');
    expect(urls[0]!.searchParams.get('cursor')).toBe('c9');
    expect(urls[1]!.pathname).toBe('/api/v1/users/me/friends');
  });
});
