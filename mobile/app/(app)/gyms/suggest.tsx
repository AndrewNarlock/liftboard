import { useLocalSearchParams } from 'expo-router';

import { SuggestGymScreen } from '@/features/gyms/SuggestGymScreen';
import { parsePosition } from '@/features/gyms/routeParams';

/** Suggest a missing gym at the position passed from the map. */
export default function SuggestGymRoute() {
  const { latitude, longitude } = useLocalSearchParams<{ latitude?: string; longitude?: string }>();
  return <SuggestGymScreen position={parsePosition(latitude, longitude)} />;
}
