import { callApi, callApiAs, callApiNoContent } from '@/api/call';
import { api, type ApiClient } from '@/api/client';
import type { FollowSuggestions, PeoplePage, PeopleSearchResult, Relationship } from '@/api/schema';

/** Calls to the follow, block and people endpoints. Every function throws `ApiFailure` on failure. */

/** Which list of people to read. */
export type PeopleListKind = 'followers' | 'following' | 'friends' | 'requests' | 'blocked';

/** Follows a lifter: at once on a public profile, as a request on a followers-only one. */
export function follow(username: string, client: ApiClient = api): Promise<Relationship> {
  return callApi(client.POST('/api/v1/users/{username}/follow', { params: { path: { username } } }));
}

/** Unfollows a lifter, or withdraws a request. */
export function unfollow(username: string, client: ApiClient = api): Promise<Relationship> {
  return callApi(client.DELETE('/api/v1/users/{username}/follow', { params: { path: { username } } }));
}

/** Blocks a lifter. */
export function block(username: string, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.POST('/api/v1/users/{username}/block', { params: { path: { username } } }));
}

/** Unblocks a lifter. */
export function unblock(username: string, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.DELETE('/api/v1/users/{username}/block', { params: { path: { username } } }));
}

/** Accepts a request to follow the signed-in user. */
export function acceptRequest(username: string, client: ApiClient = api): Promise<void> {
  return callApiNoContent(
    client.POST('/api/v1/users/me/follow-requests/{username}/accept', { params: { path: { username } } }),
  );
}

/** Declines a request to follow the signed-in user. */
export function declineRequest(username: string, client: ApiClient = api): Promise<void> {
  return callApiNoContent(
    client.POST('/api/v1/users/me/follow-requests/{username}/decline', { params: { path: { username } } }),
  );
}

/** Removes one of the signed-in user's followers. */
export function removeFollower(username: string, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.DELETE('/api/v1/users/me/followers/{username}', { params: { path: { username } } }));
}

/**
 * One page of a list of people.
 *
 * @param kind which list; `followers` and `following` need `username`, the others are the signed-in user's
 * @param username whose followers or following
 * @param cursor the previous page's `nextCursor`
 */
export function getPeople(kind: PeopleListKind, username: string | undefined, cursor?: string, client: ApiClient = api): Promise<PeoplePage> {
  const query = cursor ? { cursor } : {};
  switch (kind) {
    case 'followers':
      return callApiAs<PeoplePage>(
        client.GET('/api/v1/users/{username}/followers', { params: { path: { username: username ?? '' }, query } }),
      );
    case 'following':
      return callApiAs<PeoplePage>(
        client.GET('/api/v1/users/{username}/following', { params: { path: { username: username ?? '' }, query } }),
      );
    case 'friends':
      return callApiAs<PeoplePage>(client.GET('/api/v1/users/me/friends', { params: { query } }));
    case 'requests':
      return callApiAs<PeoplePage>(client.GET('/api/v1/users/me/follow-requests', { params: { query } }));
    case 'blocked':
      return callApiAs<PeoplePage>(client.GET('/api/v1/users/me/blocks', { params: { query } }));
  }
}

/** Finds lifters by part of a username or display name (2 to 30 characters). */
export function searchPeople(q: string, client: ApiClient = api): Promise<PeopleSearchResult> {
  return callApiAs<PeopleSearchResult>(client.GET('/api/v1/users/search', { params: { query: { q } } }));
}

/** Lifters who lift at the signed-in user's gyms, to follow. */
export function getSuggestions(client: ApiClient = api): Promise<FollowSuggestions> {
  return callApiAs<FollowSuggestions>(client.GET('/api/v1/users/suggestions'));
}
