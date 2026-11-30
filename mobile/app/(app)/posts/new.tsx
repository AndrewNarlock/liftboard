import { useLocalSearchParams } from 'expo-router';

import { NewPostScreen } from '@/features/feed/NewPostScreen';

/** Write a text or photo post, optionally about a gym (`?gymId=`). */
export default function NewPostRoute() {
  const { gymId } = useLocalSearchParams<{ gymId?: string }>();
  return <NewPostScreen gymId={gymId} />;
}
