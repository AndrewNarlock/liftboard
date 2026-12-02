import { router } from 'expo-router';
import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { reasonsFor, type ReportReason, type ReportTargetType, useSendReport } from './reportApi';

/** Props for {@link ReportScreen}. */
export interface ReportScreenProps {
  /** What is reported. */
  readonly targetType: ReportTargetType;
  /** The post, comment or lift id; not for a profile. */
  readonly targetId?: string;
  /** The profile's username; only for a profile. */
  readonly username?: string;
}

const TITLES: Record<ReportTargetType, string> = {
  POST: 'Report this post',
  COMMENT: 'Report this comment',
  USER: 'Report this lifter',
  LIFT: 'Report this lift',
};

/**
 * Reports a post, comment, profile or lift to the moderators (docs/PLAN.md section 5.6). The
 * person reported is never told who reported them. A moderator looks within 24 hours.
 */
export function ReportScreen({ targetType, targetId, username }: ReportScreenProps) {
  const { colors, spacing, radius } = useTheme();
  const [reason, setReason] = useState<ReportReason | null>(null);
  const [details, setDetails] = useState('');
  const [missingReason, setMissingReason] = useState(false);
  const report = useSendReport();

  if (report.isSuccess) {
    return (
      <Screen title="Thanks for telling us">
        <Text style={{ color: colors.text, fontSize: 16 }}>
          A moderator will look at it within 24 hours. They won&apos;t say who reported it. If someone is bothering you,
          you can also block them from their profile.
        </Text>
        <PrimaryButton label="Done" onPress={() => router.back()} />
      </Screen>
    );
  }

  const submit = () => {
    if (!reason) {
      setMissingReason(true);
      return;
    }
    const trimmed = details.trim();
    report.mutate({
      targetType,
      ...(targetType === 'USER' ? { username } : { targetId }),
      reason,
      ...(trimmed ? { details: trimmed } : {}),
    });
  };

  return (
    <Screen title={TITLES[targetType]} subtitle="What is wrong?">
      <View accessibilityRole="radiogroup" style={{ gap: spacing.sm }}>
        {reasonsFor(targetType).map((choice) => {
          const checked = reason === choice.value;
          return (
            <Pressable
              key={choice.value}
              accessibilityRole="radio"
              accessibilityState={{ checked }}
              accessibilityLabel={choice.label}
              onPress={() => {
                setReason(choice.value);
                setMissingReason(false);
              }}
              style={[
                styles.option,
                {
                  borderColor: checked ? colors.primary : colors.border,
                  backgroundColor: colors.surface,
                  borderRadius: radius.md,
                  padding: spacing.md,
                },
              ]}
            >
              <Text style={{ color: colors.text, fontSize: 16, fontWeight: checked ? '600' : '400' }}>{choice.label}</Text>
            </Pressable>
          );
        })}
      </View>
      <FormMessage message={missingReason ? 'Choose what is wrong.' : null} />
      <TextField
        label="Details (optional)"
        value={details}
        onChangeText={setDetails}
        multiline
        maxLength={500}
        hint="Anything that helps the moderator decide."
      />
      <FormMessage message={report.isError ? submitMessage(report.error) : null} />
      <PrimaryButton label="Send report" onPress={submit} loading={report.isPending} />
    </Screen>
  );
}

const styles = StyleSheet.create({
  option: { borderWidth: 2 },
});
