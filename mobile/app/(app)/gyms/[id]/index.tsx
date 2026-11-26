import { useLocalSearchParams } from 'expo-router';

import { GymDetailScreen } from '@/features/gyms/GymDetailScreen';

/** One gym. */
export default function GymRoute() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return <GymDetailScreen id={id} />;
}
