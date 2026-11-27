import { useLocalSearchParams } from 'expo-router';

import { LogLiftScreen } from '@/features/lifts/LogLiftScreen';

/** Log a lift, optionally at a given gym (`?gymId=`). */
export default function LogLiftRoute() {
  const { gymId } = useLocalSearchParams<{ gymId?: string }>();
  return <LogLiftScreen gymId={gymId} />;
}
