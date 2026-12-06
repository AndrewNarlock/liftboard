import { useLocalSearchParams } from 'expo-router';

import { NewPostScreen } from '@/features/feed/NewPostScreen';

/** Write a text post, optionally about a gym (`?gymId=`) or starting from some text (`?text=`, from "Share to feed"). */
export default function NewPostRoute() {
  const { gymId, text } = useLocalSearchParams<{ gymId?: string; text?: string }>();
  return <NewPostScreen gymId={gymId} initialText={text} />;
}
