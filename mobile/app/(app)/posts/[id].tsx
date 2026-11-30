import { useLocalSearchParams } from 'expo-router';

import { PostDetailScreen } from '@/features/feed/PostDetailScreen';

/** One post and its comments. */
export default function PostRoute() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return <PostDetailScreen postId={id} />;
}
