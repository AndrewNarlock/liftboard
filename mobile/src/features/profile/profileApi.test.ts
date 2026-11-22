import { ApiFailure } from '@/api/errors';
import { jsonResponse, mockFetch } from '@/test/render';

import { getProfile, removeAvatar } from './profileApi';

describe('profileApi', () => {
  it('reads another user by username', async () => {
    const fetchMock = mockFetch(async () =>
      jsonResponse(200, { username: 'alex', isPrivate: true, isSelf: false, memberSince: '2026-01-01T00:00:00Z' }),
    );

    const profile = await getProfile('alex');

    expect(profile.isPrivate).toBe(true);
    expect(new URL((fetchMock.mock.calls[0]?.[0] as Request).url).pathname).toBe('/api/v1/users/alex');
  });

  it('turns a missing user into an ApiFailure', async () => {
    mockFetch(async () => jsonResponse(404, { code: 'NOT_FOUND', status: 404, detail: 'No such user.' }));

    await expect(getProfile('nobody')).rejects.toMatchObject({ kind: 'api', code: 'NOT_FOUND' });
  });

  it('removes the avatar', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, { username: 'sam' }));

    await removeAvatar();

    expect((fetchMock.mock.calls[0]?.[0] as Request).method).toBe('DELETE');
  });

  it('reports an empty success response as a failure', async () => {
    mockFetch(async () => new Response(null, { status: 200 }));

    await expect(removeAvatar()).rejects.toBeInstanceOf(ApiFailure);
  });
});
