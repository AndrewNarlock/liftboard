import { useLocalSearchParams } from 'expo-router';

import { LogLiftScreen } from '@/features/lifts/LogLiftScreen';

/** Log a lift, optionally at a given gym (`?gymId=`) and for a given lift (`?liftType=SQUAT`). */
export default function LogLiftRoute() {
  const { gymId, liftType } = useLocalSearchParams<{ gymId?: string; liftType?: string }>();
  return <LogLiftScreen gymId={gymId} liftType={liftType} />;
}
