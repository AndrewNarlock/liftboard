import { QueryClient } from '@tanstack/react-query';
import { fireEvent, screen, waitFor } from '@testing-library/react-native';
import * as Location from 'expo-location';
import { router } from 'expo-router';
import * as ImagePicker from 'expo-image-picker';

import type { InfiniteData } from '@tanstack/react-query';
import type { PostPage } from '@/api/schema';
import { mockApi, requestTo, requestsOf } from '@/test/api';
import { EMPTY_POSTS, post } from '@/test/fixtures';
import { jsonResponse, renderWithProviders } from '@/test/render';

import { FeedScreen } from './FeedScreen';
import { NewPostScreen } from './NewPostScreen';
import { PostCard, rankChangeText } from './PostCard';
import { PostDetailScreen } from './PostDetailScreen';
import { feedKeys, updateCachedPost, withLike } from './useFeed';
import { UserPosts } from './UserPosts';

jest.mock('expo-location', () => ({
  Accuracy: { Balanced: 3 },
  requestForegroundPermissionsAsync: jest.fn(),
  getForegroundPermissionsAsync: jest.fn(),
  getLastKnownPositionAsync: jest.fn(),
  getCurrentPositionAsync: jest.fn(),
}));

jest.mock('expo-image-picker', () => ({
  requestMediaLibraryPermissionsAsync: jest.fn(async () => ({ granted: true })),
  launchImageLibraryAsync: jest.fn(),
}));

jest.mock('expo-image-manipulator', () => ({
  SaveFormat: { JPEG: 'jpeg' },
  ImageManipulator: {
    manipulate: jest.fn(() => ({
      resize: jest.fn(),
      renderAsync: jest.fn(async () => ({ saveAsync: jest.fn(async () => ({ uri: 'file:///cache/photo.jpg' })) })),
    })),
  },
}));

const location = jest.mocked(Location);
const ME = { id: 'u1', username: 'sam_lifts', unitPreference: 'KG', profileVisibility: 'PUBLIC' };
const IRON_TEMPLE = { id: 'g1', name: 'Iron Temple', latitude: 47.25, longitude: -122.45, status: 'ACTIVE', source: 'OSM' };
const BARBELL_BARN = { id: 'g2', name: 'Barbell Barn', latitude: 47.26, longitude: -122.45, status: 'ACTIVE', source: 'OSM' };

beforeEach(() => {
  jest.clearAllMocks();
  location.getForegroundPermissionsAsync.mockResolvedValue({ granted: false } as never);
});

describe('FeedScreen', () => {
  it('shows the Following tab, then loads the next page with the cursor', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/feed': (request: Request) =>
        new URL(request.url).searchParams.get('cursor') === 'c1'
          ? jsonResponse(200, { posts: [post('p3', { body: 'Older post' })] })
          : jsonResponse(200, { posts: [post('p1', { body: 'Hello gym' }), post('p2')], nextCursor: 'c1' }),
    });
    await renderWithProviders(<FeedScreen />);

    expect(await screen.findByText('Hello gym')).toBeOnTheScreen();
    expect(new URL(requestTo(fetchMock, 'GET', '/api/v1/feed')!.url).searchParams.get('tab')).toBe('FOLLOWING');

    await fireEvent.press(screen.getByRole('button', { name: 'Show more posts' }));

    expect(await screen.findByText('Older post')).toBeOnTheScreen();
    expect(screen.queryByRole('button', { name: 'Show more posts' })).toBeNull();
  });

  it('explains an empty tab and switches tabs', async () => {
    const fetchMock = mockApi({ 'GET /api/v1/users/me': ME, 'GET /api/v1/feed': EMPTY_POSTS });
    await renderWithProviders(<FeedScreen />);
    expect(await screen.findByText(/Nothing here yet/)).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('radio', { name: 'Friends' }));

    expect(await screen.findByText(/No posts from friends yet/)).toBeOnTheScreen();
    const tabs = fetchMock.mock.calls.map((call) => new URL((call[0] as Request).url).searchParams.get('tab'));
    expect(tabs).toContain('FRIENDS');
  });

  it('sends the phone location for Nearby only when the app already has permission', async () => {
    location.getForegroundPermissionsAsync.mockResolvedValue({ granted: true } as never);
    location.getLastKnownPositionAsync.mockResolvedValue({ coords: { latitude: 47.2, longitude: -122.5 } } as never);
    const fetchMock = mockApi({ 'GET /api/v1/users/me': ME, 'GET /api/v1/feed': EMPTY_POSTS });
    await renderWithProviders(<FeedScreen />);
    await screen.findByText(/Nothing here yet/);

    await fireEvent.press(screen.getByRole('radio', { name: 'Nearby' }));

    expect(await screen.findByText(/No posts about gyms near you yet/)).toBeOnTheScreen();
    const nearby = fetchMock.mock.calls
      .map((call) => new URL((call[0] as Request).url).searchParams)
      .filter((params) => params.get('tab') === 'NEARBY');
    expect(nearby).toHaveLength(1);
    expect(nearby[0]!.get('latitude')).toBe('47.2');
    expect(nearby[0]!.get('longitude')).toBe('-122.5');
    expect(location.requestForegroundPermissionsAsync).not.toHaveBeenCalled();
  });

  it('asks the server to use the latest lift when location is off', async () => {
    const fetchMock = mockApi({ 'GET /api/v1/users/me': ME, 'GET /api/v1/feed': EMPTY_POSTS });
    await renderWithProviders(<FeedScreen />);
    await screen.findByText(/Nothing here yet/);

    await fireEvent.press(screen.getByRole('radio', { name: 'Nearby' }));
    await screen.findByText(/No posts about gyms near you yet/);

    const nearby = fetchMock.mock.calls
      .map((call) => new URL((call[0] as Request).url).searchParams)
      .find((params) => params.get('tab') === 'NEARBY');
    expect(nearby?.has('latitude')).toBe(false);
  });

  it('offers a retry when the feed fails, and opens new post and people search', async () => {
    let calls = 0;
    mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/feed': () => {
        calls += 1;
        return calls === 1 ? jsonResponse(500, { code: 'INTERNAL_ERROR', status: 500 }) : jsonResponse(200, { posts: [post('p1')] });
      },
    });
    await renderWithProviders(<FeedScreen />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Try again' }));
    expect(await screen.findByText('Post p1')).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'New post' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Find lifters' }));
    expect(router.push).toHaveBeenCalledWith('/posts/new');
    expect(router.push).toHaveBeenCalledWith('/people/search');
  });
});

describe('PostCard', () => {
  it('marks a followers-only post', async () => {
    const view = await renderWithProviders(<PostCard post={post('p1', { audience: 'FOLLOWERS', gym: { id: 'g1', name: 'Iron Temple' } })} unit="KG" />);
    expect(screen.getByText(/Iron Temple · Followers only/)).toBeOnTheScreen();
    await view.unmount();

    await renderWithProviders(<PostCard post={post('p2', { gym: { id: 'g1', name: 'Iron Temple' } })} unit="KG" />);
    expect(screen.queryByText(/Followers only/)).toBeNull();
  });

  it('shows a record post with its lift and rank change', async () => {
    await renderWithProviders(
      <PostCard
        post={post('p1', {
          kind: 'RECORD',
          body: 'Finally',
          gym: { id: 'g1', name: 'Iron Temple' },
          record: { liftId: 'l1', liftType: 'BENCH', weightKg: 130, reps: 1, e1rmKg: 130, tier: 'UNVERIFIED', oldRank: 4, newRank: 1 },
        })}
        unit="KG"
      />,
    );

    expect(screen.getByText('Bench 130 kg × 1')).toBeOnTheScreen();
    expect(screen.getByText('Moved from 4th to 1st at Iron Temple')).toBeOnTheScreen();
    expect(screen.getByText('Finally')).toBeOnTheScreen();
  });

  it('likes at once and calls the server, and undoes the like if the server refuses', async () => {
    let refuse = false;
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/feed': { posts: [post('p1', { likeCount: 2 })] },
      'POST /api/v1/posts/p1/like': () =>
        refuse ? jsonResponse(429, { code: 'RATE_LIMITED', status: 429, detail: 'Slow down.' }) : new Response(null, { status: 204 }),
      'DELETE /api/v1/posts/p1/like': () => new Response(null, { status: 204 }),
    });
    await renderWithProviders(<FeedScreen />);

    await fireEvent.press(await screen.findByRole('button', { name: 'Like' }));
    expect(await screen.findByText('♥ 3')).toBeOnTheScreen();
    await waitFor(() => expect(requestsOf(fetchMock)).toContain('POST /api/v1/posts/p1/like'));

    await fireEvent.press(screen.getByRole('button', { name: 'Unlike' }));
    expect(await screen.findByText('♡ 2')).toBeOnTheScreen();

    refuse = true;
    await fireEvent.press(screen.getByRole('button', { name: 'Like' }));
    expect(await screen.findByText('Too many attempts. Please wait a moment and try again.')).toBeOnTheScreen();
    expect(screen.getByText('♡ 2')).toBeOnTheScreen();
  });

  it('lets the author delete after confirming, and opens the post from the comment count', async () => {
    const fetchMock = mockApi({ 'DELETE /api/v1/posts/p1': () => new Response(null, { status: 204 }) });
    const onDeleted = jest.fn();
    await renderWithProviders(<PostCard post={post('p1', { isMine: true, commentCount: 4 })} unit="KG" onDeleted={onDeleted} />);

    await fireEvent.press(screen.getByRole('button', { name: '4 comments' }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/posts/[id]', params: { id: 'p1' } });

    await fireEvent.press(screen.getByRole('button', { name: 'Delete post' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Keep post' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Delete post' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Confirm delete post' }));

    await waitFor(() => expect(onDeleted).toHaveBeenCalled());
    expect(requestsOf(fetchMock)).toEqual(['DELETE /api/v1/posts/p1']);
  });

  it('opens the author profile and hides delete on other people posts', async () => {
    await renderWithProviders(<PostCard post={post('p1')} unit="LB" />);
    expect(screen.queryByRole('button', { name: 'Delete post' })).toBeNull();
    await fireEvent.press(screen.getByRole('button', { name: "Open Kim's profile" }));
    expect(router.push).toHaveBeenCalledWith({ pathname: '/users/[username]', params: { username: 'kim' } });
  });
});

describe('rank changes and cached posts', () => {
  it('describes each kind of rank change', () => {
    expect(rankChangeText(null, null)).toBeNull();
    expect(rankChangeText(undefined, 3)).toBe('Entered the board in 3rd');
    expect(rankChangeText(2, 2)).toBe('Holds 2nd');
    expect(rankChangeText(12, 11)).toBe('Moved from 12th to 11th');
  });

  it('adds or removes a like once, never below zero', () => {
    const p = post('p1', { likeCount: 0 });
    expect(withLike(p, true)).toMatchObject({ likedByMe: true, likeCount: 1 });
    expect(withLike(p, false)).toBe(p);
    expect(withLike({ ...p, likedByMe: true }, false).likeCount).toBe(0);
  });

  it('updates a post in pages and on its own', () => {
    const queryClient = new QueryClient();
    queryClient.setQueryData(feedKeys.user('kim'), { pages: [{ posts: [post('p1'), post('p2')] }], pageParams: [undefined] });
    queryClient.setQueryData(feedKeys.post('p1'), post('p1'));
    updateCachedPost(queryClient, 'p1', (p) => ({ ...p, commentCount: 9 }));
    const pages = queryClient.getQueryData<InfiniteData<PostPage>>(feedKeys.user('kim'))!;
    expect(pages.pages[0]!.posts.map((p) => p.commentCount)).toEqual([9, 0]);
    expect(queryClient.getQueryData<{ commentCount: number }>(feedKeys.post('p1'))!.commentCount).toBe(9);
  });
});

describe('PostDetailScreen', () => {
  it('shows the post and its comments, and adds a comment', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/posts/p1': post('p1', { body: 'Deadlift day', commentCount: 1 }),
      'GET /api/v1/posts/p1/comments': {
        comments: [{ id: 'c1', author: { username: 'ann', displayName: 'Ann' }, body: 'Strong!', canDelete: true, createdAt: '2026-11-27T10:00:00Z' }],
      },
      'POST /api/v1/posts/p1/comments': () =>
        jsonResponse(201, { id: 'c2', author: { username: 'sam_lifts' }, body: 'Thanks', canDelete: true, createdAt: '2026-11-27T11:00:00Z' }),
      'DELETE /api/v1/comments/c1': () => new Response(null, { status: 204 }),
    });
    await renderWithProviders(<PostDetailScreen postId="p1" />);

    expect(await screen.findByText('Deadlift day')).toBeOnTheScreen();
    expect(await screen.findByText(/Strong!/)).toBeOnTheScreen();
    // Someone else's comment can be reported.
    expect(await screen.findByRole('button', { name: 'Report comment by Ann' })).toBeOnTheScreen();

    await fireEvent.changeText(screen.getByLabelText('Add a comment'), '  Thanks  ');
    await fireEvent.press(screen.getByRole('button', { name: 'Comment' }));

    await waitFor(() => expect(requestsOf(fetchMock)).toContain('POST /api/v1/posts/p1/comments'));
    expect(await requestTo(fetchMock, 'POST', '/api/v1/posts/p1/comments')!.json()).toEqual({ body: 'Thanks' });
    await waitFor(() => expect(screen.getByLabelText('Add a comment').props.value).toBe(''));

    await fireEvent.press(screen.getByRole('button', { name: 'Delete comment by Ann' }));
    await waitFor(() => expect(requestsOf(fetchMock)).toContain('DELETE /api/v1/comments/c1'));
  });

  it('says when a post is not available, such as after a block', async () => {
    mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/posts/gone': () => jsonResponse(404, { code: 'NOT_FOUND', status: 404 }),
      'GET /api/v1/posts/gone/comments': () => jsonResponse(404, { code: 'NOT_FOUND', status: 404 }),
    });
    await renderWithProviders(<PostDetailScreen postId="gone" />);

    expect(await screen.findByText('This post is not available.')).toBeOnTheScreen();
  });

  it('blocks a comment that is too long', async () => {
    mockApi({ 'GET /api/v1/users/me': ME, 'GET /api/v1/posts/p1': post('p1'), 'GET /api/v1/posts/p1/comments': { comments: [] } });
    await renderWithProviders(<PostDetailScreen postId="p1" />);
    expect(await screen.findByText('No comments yet.')).toBeOnTheScreen();

    await fireEvent.changeText(screen.getByLabelText('Add a comment'), 'x'.repeat(1001));

    expect(screen.getByText('At most 1000 characters')).toBeOnTheScreen();
    expect(screen.getByRole('button', { name: 'Comment' })).toBeDisabled();
  });
});

describe('NewPostScreen', () => {
  it('posts for everyone about the gym from the route, which puts it on Nearby, and goes back', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/gyms/g1': IRON_TEMPLE,
      'POST /api/v1/posts': () => jsonResponse(201, post('p9')),
    });
    await renderWithProviders(<NewPostScreen gymId="g1" />);

    expect(await screen.findByLabelText('Gym Iron Temple')).toBeOnTheScreen();
    expect(screen.getByRole('radio', { name: 'Everyone' })).toBeChecked();
    expect(screen.getByText(/Shows on Nearby for lifters around the gym/)).toBeOnTheScreen();
    expect(screen.getByRole('button', { name: 'Post' })).toBeDisabled();
    await fireEvent.changeText(screen.getByLabelText('What happened?'), ' Leg day ');
    await fireEvent.press(screen.getByRole('button', { name: 'Post' }));

    await waitFor(() => expect(router.back).toHaveBeenCalled());
    expect(await requestTo(fetchMock, 'POST', '/api/v1/posts')!.json()).toEqual({ body: 'Leg day', gymId: 'g1', audience: 'PUBLIC' });
  });

  it('picks the nearest gym for a post for everyone, and lets the lifter change it', async () => {
    location.getForegroundPermissionsAsync.mockResolvedValue({ granted: true } as never);
    location.getLastKnownPositionAsync.mockResolvedValue({ coords: { latitude: 47.25, longitude: -122.45 } } as never);
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/gyms/nearby': { gyms: [{ ...IRON_TEMPLE, distanceMeters: 120 }, { ...BARBELL_BARN, distanceMeters: 900 }] },
      'POST /api/v1/posts': () => jsonResponse(201, post('p9')),
    });
    await renderWithProviders(<NewPostScreen />);

    expect(await screen.findByText('Nearest gym to you')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Change gym' }));
    await fireEvent.press(await screen.findByRole('button', { name: 'Choose Barbell Barn' }));
    expect(await screen.findByLabelText('Gym Barbell Barn')).toBeOnTheScreen();
    await fireEvent.changeText(screen.getByLabelText('What happened?'), 'Open gym tonight');
    await fireEvent.press(screen.getByRole('button', { name: 'Post' }));

    await waitFor(() => expect(router.back).toHaveBeenCalled());
    expect(await requestTo(fetchMock, 'POST', '/api/v1/posts')!.json()).toEqual({ body: 'Open gym tonight', gymId: 'g2', audience: 'PUBLIC' });
  });

  it('asks for a gym before posting for everyone, and needs none for followers only', async () => {
    const fetchMock = mockApi({ 'GET /api/v1/users/me': ME, 'POST /api/v1/posts': () => jsonResponse(201, post('p9')) });
    await renderWithProviders(<NewPostScreen />);
    await fireEvent.changeText(screen.getByLabelText('What happened?'), 'Rest day');
    await fireEvent.press(screen.getByRole('button', { name: 'Post' }));

    expect(await screen.findByText('Choose a gym, so lifters nearby can see it.')).toBeOnTheScreen();
    expect(requestTo(fetchMock, 'POST', '/api/v1/posts')).toBeUndefined();

    await fireEvent.press(screen.getByRole('radio', { name: 'Followers only' }));
    expect(screen.queryByLabelText('Find your gym')).toBeNull();
    expect(screen.getByText('Only your followers see it, in their feed and on your profile.')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Post' }));

    await waitFor(() => expect(router.back).toHaveBeenCalled());
    expect(await requestTo(fetchMock, 'POST', '/api/v1/posts')!.json()).toEqual({ body: 'Rest day', audience: 'FOLLOWERS' });
  });

  it('keeps the gym from the route on a followers-only post', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/gyms/g1': IRON_TEMPLE,
      'POST /api/v1/posts': () => jsonResponse(201, post('p9')),
    });
    await renderWithProviders(<NewPostScreen gymId="g1" />);
    await screen.findByLabelText('Gym Iron Temple');
    await fireEvent.press(screen.getByRole('radio', { name: 'Followers only' }));
    await fireEvent.changeText(screen.getByLabelText('What happened?'), 'Squats');
    await fireEvent.press(screen.getByRole('button', { name: 'Post' }));

    await waitFor(() => expect(router.back).toHaveBeenCalled());
    expect(await requestTo(fetchMock, 'POST', '/api/v1/posts')!.json()).toEqual({ body: 'Squats', gymId: 'g1', audience: 'FOLLOWERS' });
  });

  it('gives a followers-only profile no choice: its posts are for followers', async () => {
    const fetchMock = mockApi({
      'GET /api/v1/users/me': { ...ME, profileVisibility: 'FOLLOWERS' },
      'POST /api/v1/posts': () => jsonResponse(201, post('p9', { audience: 'FOLLOWERS' })),
    });
    await renderWithProviders(<NewPostScreen />);

    expect(await screen.findByText('Your profile is followers-only, so only your followers see your posts.')).toBeOnTheScreen();
    expect(screen.queryByRole('radio', { name: 'Everyone' })).toBeNull();
    await fireEvent.changeText(screen.getByLabelText('What happened?'), 'Quiet day');
    await fireEvent.press(screen.getByRole('button', { name: 'Post' }));

    await waitFor(() => expect(router.back).toHaveBeenCalled());
    expect(await requestTo(fetchMock, 'POST', '/api/v1/posts')!.json()).toEqual({ body: 'Quiet day', audience: 'FOLLOWERS' });
  });

  it('shows why the server refused who the post is for', async () => {
    mockApi({
      'GET /api/v1/users/me': ME,
      'GET /api/v1/gyms/g1': IRON_TEMPLE,
      'POST /api/v1/posts': () =>
        jsonResponse(400, {
          code: 'VALIDATION_FAILED',
          status: 400,
          errors: [{ field: 'audience', message: 'your profile is followers-only, so your posts are for your followers' }],
        }),
    });
    await renderWithProviders(<NewPostScreen gymId="g1" />);
    await screen.findByLabelText('Gym Iron Temple');
    await fireEvent.changeText(screen.getByLabelText('What happened?'), 'Hi');
    await fireEvent.press(screen.getByRole('button', { name: 'Post' }));

    expect(await screen.findByText(/your posts are for your followers/)).toBeOnTheScreen();
    expect(router.back).not.toHaveBeenCalled();
  });

  it('uploads a photo straight to storage, then posts it', async () => {
    jest.mocked(ImagePicker.launchImageLibraryAsync).mockResolvedValueOnce({
      canceled: false,
      assets: [{ uri: 'file:///picked.jpg', width: 4000, height: 3000 }],
    } as never);
    const calls: string[] = [];
    const fetchMock = mockApi({
      'POST /api/v1/media/uploads': async (request: Request) => {
        calls.push('ticket');
        expect(await request.json()).toMatchObject({ purpose: 'POST_PHOTO', contentType: 'image/jpeg' });
        return jsonResponse(201, { uploadId: 'up1', url: '/api/v1/media/local/quarantine/uploads/up1?sig=a', method: 'PUT', headers: {}, expiresAt: '2099-01-01T00:00:00Z' });
      },
      'PUT /api/v1/media/local/quarantine/uploads/up1': () => {
        calls.push('upload');
        return new Response(null, { status: 200 });
      },
      'POST /api/v1/posts': () => {
        calls.push('post');
        return jsonResponse(201, post('p9'));
      },
    });
    const realFetch = fetchMock.getMockImplementation()!;
    fetchMock.mockImplementation((input, init) => {
      const request = input instanceof Request ? input : new Request(input, init);
      return request.url.startsWith('file:') ? Promise.resolve(new Response(new Blob(['x'.repeat(10)]))) : realFetch(request, init);
    });
    await renderWithProviders(<NewPostScreen />);

    await fireEvent.press(screen.getByRole('button', { name: 'Add a photo' }));
    expect(await screen.findByLabelText('Chosen photo')).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('radio', { name: 'Followers only' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Post' }));

    await waitFor(() => expect(calls).toEqual(['ticket', 'upload', 'post']));
    expect(await requestTo(fetchMock, 'POST', '/api/v1/posts')!.json()).toEqual({ photoUploadId: 'up1', audience: 'FOLLOWERS' });
  });

  it('explains when photo access is denied and lets a photo be removed', async () => {
    jest.mocked(ImagePicker.requestMediaLibraryPermissionsAsync).mockResolvedValueOnce({ granted: false } as never);
    mockApi({});
    await renderWithProviders(<NewPostScreen />);

    await fireEvent.press(screen.getByRole('button', { name: 'Add a photo' }));
    expect(await screen.findByText('Allow photo access in Settings to add a photo.')).toBeOnTheScreen();

    jest.mocked(ImagePicker.launchImageLibraryAsync).mockResolvedValueOnce({
      canceled: false,
      assets: [{ uri: 'file:///picked.jpg', width: 800, height: 600 }],
    } as never);
    await fireEvent.press(screen.getByRole('button', { name: 'Add a photo' }));
    await fireEvent.press(await screen.findByRole('button', { name: 'Remove photo' }));
    expect(screen.queryByLabelText('Chosen photo')).toBeNull();
  });

  it('shows why the server refused a post', async () => {
    mockApi({ 'POST /api/v1/posts': () => jsonResponse(429, { code: 'RATE_LIMITED', status: 429, detail: 'Too many posts today.' }) });
    await renderWithProviders(<NewPostScreen />);
    await fireEvent.changeText(screen.getByLabelText('What happened?'), 'Hi');
    await fireEvent.press(screen.getByRole('radio', { name: 'Followers only' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Post' }));

    expect(await screen.findByText('Too many attempts. Please wait a moment and try again.')).toBeOnTheScreen();
    expect(router.back).not.toHaveBeenCalled();
  });
});

describe('UserPosts', () => {
  it('lists a lifter posts or says there are none', async () => {
    mockApi({ 'GET /api/v1/users/kim/posts': { posts: [post('p1', { body: 'First!' })] }, 'GET /api/v1/users/ann/posts': EMPTY_POSTS });
    const view = await renderWithProviders(<UserPosts username="kim" unit="KG" />);
    expect(await screen.findByText('First!')).toBeOnTheScreen();
    await view.unmount();

    await renderWithProviders(<UserPosts username="ann" unit="KG" />);
    expect(await screen.findByText('No posts yet.')).toBeOnTheScreen();
  });
});
