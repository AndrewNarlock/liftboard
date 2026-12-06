import {
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
  type InfiniteData,
  type QueryClient,
  type UseInfiniteQueryResult,
} from '@tanstack/react-query';

import type { ApiFailure } from '@/api/errors';
import type { Comment, CommentPage, CreatePostRequest, Post, PostPage } from '@/api/schema';

import { myProfileQueryKey } from '../profile/useMyProfile';
import { refreshProgress } from '../progress/useProgress';

import {
  createComment,
  createPost,
  deleteComment,
  deletePost,
  getComments,
  getFeed,
  getPost,
  getUserPosts,
  setLiked,
  type FeedLocation,
  type FeedTab,
} from './feedApi';

/** Cache keys for posts. Everything under `feed` holds posts, so a like can update them all at once. */
export const feedKeys = {
  all: ['feed'] as const,
  tab: (tab: FeedTab, location?: FeedLocation | null) => ['feed', 'tab', tab, location ?? null] as const,
  user: (username: string) => ['feed', 'user', username] as const,
  post: (id: string) => ['feed', 'post', id] as const,
  comments: (id: string) => ['comments', id] as const,
};

/**
 * Loads a feed tab a page at a time, newest first.
 *
 * @param tab which tab
 * @param location for Nearby; `null` lets the server use the gym of the latest lift
 * @param enabled `false` to wait, for example while the phone's location is being read
 */
export function useFeed(
  tab: FeedTab,
  location?: FeedLocation | null,
  enabled = true,
): UseInfiniteQueryResult<InfiniteData<PostPage>, ApiFailure> {
  return useInfiniteQuery<PostPage, ApiFailure, InfiniteData<PostPage>, ReturnType<typeof feedKeys.tab>, string | undefined>({
    queryKey: feedKeys.tab(tab, location),
    queryFn: ({ pageParam }) => getFeed(tab, location, pageParam),
    initialPageParam: undefined,
    getNextPageParam: (last) => last.nextCursor ?? undefined,
    enabled,
  });
}

/** Loads a lifter's posts a page at a time, newest first. */
export function useUserPosts(username: string): UseInfiniteQueryResult<InfiniteData<PostPage>, ApiFailure> {
  return useInfiniteQuery<PostPage, ApiFailure, InfiniteData<PostPage>, ReturnType<typeof feedKeys.user>, string | undefined>({
    queryKey: feedKeys.user(username),
    queryFn: ({ pageParam }) => getUserPosts(username, pageParam),
    initialPageParam: undefined,
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  });
}

/** Loads one post. */
export function usePost(id: string) {
  return useQuery<Post, ApiFailure>({ queryKey: feedKeys.post(id), queryFn: () => getPost(id) });
}

/** Applies a change to one post wherever it is cached: in feed pages, profile pages and on its own. */
export function updateCachedPost(queryClient: QueryClient, id: string, change: (post: Post) => Post): void {
  queryClient.setQueriesData<InfiniteData<PostPage> | Post>({ queryKey: feedKeys.all }, (data) => {
    if (!data) {
      return data;
    }
    if ('pages' in data) {
      return { ...data, pages: data.pages.map((page) => ({ ...page, posts: page.posts.map((p) => (p.id === id ? change(p) : p)) })) };
    }
    return data.id === id ? change(data) : data;
  });
}

/** The post with a like added or removed, as the app shows it before the server confirms. */
export function withLike(post: Post, liked: boolean): Post {
  if (post.likedByMe === liked) {
    return post;
  }
  return { ...post, likedByMe: liked, likeCount: Math.max(0, post.likeCount + (liked ? 1 : -1)) };
}

/**
 * Likes or unlikes a post. The change shows at once everywhere the post is on screen; if the server
 * refuses, the post goes back to how it was.
 */
export function useToggleLike() {
  const queryClient = useQueryClient();
  return useMutation<void, ApiFailure, { id: string; liked: boolean }>({
    mutationFn: ({ id, liked }) => setLiked(id, liked),
    onMutate: ({ id, liked }) => {
      updateCachedPost(queryClient, id, (post) => withLike(post, liked));
    },
    onError: (_error, { id, liked }) => {
      updateCachedPost(queryClient, id, (post) => withLike(post, !liked));
    },
  });
}

/** Makes a post, then refreshes the feed, the author's profile and their badges. */
export function useCreatePost() {
  const queryClient = useQueryClient();
  return useMutation<Post, ApiFailure, CreatePostRequest>({
    mutationFn: (body) => createPost(body),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: feedKeys.all });
      void queryClient.invalidateQueries({ queryKey: myProfileQueryKey });
      refreshProgress(queryClient);
    },
  });
}

/** Deletes one of the signed-in user's posts. */
export function useDeletePost() {
  const queryClient = useQueryClient();
  return useMutation<void, ApiFailure, string>({
    mutationFn: (id) => deletePost(id),
    onSuccess: (_nothing, id) => {
      queryClient.removeQueries({ queryKey: feedKeys.post(id) });
      void queryClient.invalidateQueries({ queryKey: feedKeys.all });
    },
  });
}

/** Loads a post's comments a page at a time, oldest first. */
export function useComments(postId: string): UseInfiniteQueryResult<InfiniteData<CommentPage>, ApiFailure> {
  return useInfiniteQuery<CommentPage, ApiFailure, InfiniteData<CommentPage>, ReturnType<typeof feedKeys.comments>, string | undefined>({
    queryKey: feedKeys.comments(postId),
    queryFn: ({ pageParam }) => getComments(postId, pageParam),
    initialPageParam: undefined,
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  });
}

/** Writes a comment; the comment count goes up at once. */
export function useCreateComment(postId: string) {
  const queryClient = useQueryClient();
  return useMutation<Comment, ApiFailure, string>({
    mutationFn: (body) => createComment(postId, body),
    onSuccess: () => {
      updateCachedPost(queryClient, postId, (post) => ({ ...post, commentCount: post.commentCount + 1 }));
      void queryClient.invalidateQueries({ queryKey: feedKeys.comments(postId) });
    },
  });
}

/** Deletes a comment; the comment count goes down at once. */
export function useDeleteComment(postId: string) {
  const queryClient = useQueryClient();
  return useMutation<void, ApiFailure, string>({
    mutationFn: (id) => deleteComment(id),
    onSuccess: () => {
      updateCachedPost(queryClient, postId, (post) => ({ ...post, commentCount: Math.max(0, post.commentCount - 1) }));
      void queryClient.invalidateQueries({ queryKey: feedKeys.comments(postId) });
    },
  });
}
