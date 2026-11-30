import { callApi, callApiAs, callApiNoContent } from '@/api/call';
import { api, type ApiClient } from '@/api/client';
import type { Comment, CommentPage, CreatePostRequest, Post, PostPage } from '@/api/schema';

/** Calls to the feed, post, like and comment endpoints. Every function throws `ApiFailure` on failure. */

/** The feed's tabs. */
export type FeedTab = 'FOLLOWING' | 'FRIENDS' | 'NEARBY';

/** A point for the Nearby tab. Sent with the request only; the server never stores it. */
export interface FeedLocation {
  readonly latitude: number;
  readonly longitude: number;
}

/**
 * One page of a feed tab, newest first.
 *
 * @param tab which tab
 * @param location for Nearby; without it the server uses the gym of the latest lift
 * @param cursor the previous page's `nextCursor`
 */
export function getFeed(tab: FeedTab, location?: FeedLocation | null, cursor?: string, client: ApiClient = api): Promise<PostPage> {
  return callApiAs<PostPage>(
    client.GET('/api/v1/feed', {
      params: {
        query: {
          tab,
          ...(tab === 'NEARBY' && location ? { latitude: location.latitude, longitude: location.longitude } : {}),
          ...(cursor ? { cursor } : {}),
        },
      },
    }),
  );
}

/** One page of a lifter's posts, newest first. */
export function getUserPosts(username: string, cursor?: string, client: ApiClient = api): Promise<PostPage> {
  return callApiAs<PostPage>(
    client.GET('/api/v1/users/{username}/posts', { params: { path: { username }, query: cursor ? { cursor } : {} } }),
  );
}

/** Posts a lift (with `liftId`) or a text and photo post. */
export function createPost(body: CreatePostRequest, client: ApiClient = api): Promise<Post> {
  return callApiAs<Post>(client.POST('/api/v1/posts', { body }));
}

/** One post. */
export function getPost(id: string, client: ApiClient = api): Promise<Post> {
  return callApiAs<Post>(client.GET('/api/v1/posts/{id}', { params: { path: { id } } }));
}

/** Deletes one of the signed-in user's posts. */
export function deletePost(id: string, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.DELETE('/api/v1/posts/{id}', { params: { path: { id } } }));
}

/** Likes or unlikes a post. */
export function setLiked(id: string, liked: boolean, client: ApiClient = api): Promise<void> {
  return callApiNoContent(
    liked
      ? client.POST('/api/v1/posts/{id}/like', { params: { path: { id } } })
      : client.DELETE('/api/v1/posts/{id}/like', { params: { path: { id } } }),
  );
}

/** One page of a post's comments, oldest first. */
export function getComments(postId: string, cursor?: string, client: ApiClient = api): Promise<CommentPage> {
  return callApiAs<CommentPage>(
    client.GET('/api/v1/posts/{id}/comments', { params: { path: { id: postId }, query: cursor ? { cursor } : {} } }),
  );
}

/** Writes a comment on a post. */
export function createComment(postId: string, body: string, client: ApiClient = api): Promise<Comment> {
  return callApi(client.POST('/api/v1/posts/{id}/comments', { params: { path: { id: postId } }, body: { body } }));
}

/** Deletes a comment (the signed-in user's own, or one on their post). */
export function deleteComment(id: string, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.DELETE('/api/v1/comments/{id}', { params: { path: { id } } }));
}
