import { Text, View } from 'react-native';

import type { Post } from '@/api/schema';
import { ChoiceGroup, type Choice } from '@/components/ChoiceGroup';
import { useTheme } from '@/theme';

/** Who a post is for: everyone (it shows on Nearby around its gym) or only the author's followers. */
export type PostAudience = Post['audience'];

const CHOICES: readonly Choice<PostAudience>[] = [
  { value: 'PUBLIC', label: 'Everyone' },
  { value: 'FOLLOWERS', label: 'Followers only' },
];

/** What each choice means, shown under the choice. */
export const AUDIENCE_HINTS: Record<PostAudience, string> = {
  PUBLIC: 'Shows on Nearby for lifters around the gym, on your profile and in your followers’ feeds.',
  FOLLOWERS: 'Only your followers see it, in their feed and on your profile.',
};

/** Props for {@link AudienceChoice}. */
export interface AudienceChoiceProps {
  /** The current choice. */
  readonly value: PostAudience;
  /** Called with the new choice. */
  readonly onChange: (value: PostAudience) => void;
  /** Whether the author's profile is followers-only; then their posts are for followers and there is no choice. */
  readonly privateProfile: boolean;
  /** A problem to show under it. */
  readonly error?: string;
}

/**
 * "Who can see it" for a new post. A followers-only profile gets a note instead of a choice, as the
 * server only lets public profiles post for everyone.
 */
export function AudienceChoice({ value, onChange, privateProfile, error }: AudienceChoiceProps) {
  const { colors, spacing } = useTheme();
  if (privateProfile) {
    return (
      <Text style={{ color: colors.textMuted, fontSize: 13 }}>
        Your profile is followers-only, so only your followers see your posts.
      </Text>
    );
  }
  return (
    <View style={{ gap: spacing.xs }}>
      <ChoiceGroup<PostAudience> label="Who can see it" choices={CHOICES} value={value} onChange={onChange} error={error} />
      <Text style={{ color: colors.textMuted, fontSize: 13 }}>{AUDIENCE_HINTS[value]}</Text>
    </View>
  );
}
