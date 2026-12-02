import { router } from 'expo-router';
import { Pressable, Text } from 'react-native';

import { useTheme } from '@/theme';

import type { ReportTargetType } from './reportApi';

/** Props for {@link ReportLink}. */
export interface ReportLinkProps {
  /** What is reported. */
  readonly targetType: ReportTargetType;
  /** The post, comment or lift id. */
  readonly targetId?: string;
  /** The profile's username, for a profile. */
  readonly username?: string;
  /** What screen readers announce, for example "Report comment by Sam". */
  readonly accessibilityLabel: string;
  /** Text size, to match the row it sits in. */
  readonly fontSize?: number;
}

/**
 * The small "Report" button shown on every post, comment, profile and lift that is not your own
 * (docs/PLAN.md section 5.6). It opens the report screen.
 */
export function ReportLink({ targetType, targetId, username, accessibilityLabel, fontSize = 13 }: ReportLinkProps) {
  const { colors } = useTheme();
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel}
      hitSlop={8}
      onPress={() =>
        router.push({
          pathname: '/report',
          params: { targetType, ...(targetId ? { targetId } : {}), ...(username ? { username } : {}) },
        })
      }
    >
      <Text style={{ color: colors.textMuted, fontSize }}>Report</Text>
    </Pressable>
  );
}
