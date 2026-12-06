import { useLocalSearchParams } from 'expo-router';

import { AchievementsScreen } from '@/features/progress/AchievementsScreen';

/** Another lifter's badges, opened from their profile. */
export default function UserAchievementsRoute() {
  const { username } = useLocalSearchParams<{ username: string }>();
  return <AchievementsScreen username={username} />;
}
