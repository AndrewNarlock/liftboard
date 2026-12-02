import { useLocalSearchParams } from 'expo-router';

import { ReportScreen } from '@/features/safety/ReportScreen';
import type { ReportTargetType } from '@/features/safety/reportApi';

const TYPES: readonly ReportTargetType[] = ['POST', 'COMMENT', 'USER', 'LIFT'];

/** Report a post, comment, profile or lift. */
export default function ReportRoute() {
  const { targetType, targetId, username } = useLocalSearchParams<{
    targetType: string;
    targetId?: string;
    username?: string;
  }>();
  const type = TYPES.find((t) => t === targetType) ?? 'POST';
  return <ReportScreen targetType={type} targetId={targetId} username={username} />;
}
