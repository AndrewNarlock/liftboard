import { useLocalSearchParams } from 'expo-router';

import { PublicProfileScreen } from '@/features/profile/PublicProfileScreen';

/** Another lifter's profile, opened from a leaderboard row. */
export default function UserProfileRoute() {
  const { username } = useLocalSearchParams<{ username: string }>();
  return <PublicProfileScreen username={username} />;
}
