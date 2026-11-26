import { useLocalSearchParams } from 'expo-router';

import { ReportGymScreen } from '@/features/gyms/ReportGymScreen';

/** Report a problem with a gym. */
export default function ReportGymRoute() {
  const { id } = useLocalSearchParams<{ id: string }>();
  return <ReportGymScreen id={id} />;
}
