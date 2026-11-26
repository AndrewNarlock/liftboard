import { router } from 'expo-router';
import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import type { ReportGymRequest } from '@/api/schema';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { useReportGym } from './useGyms';

type Reason = ReportGymRequest['reason'];

/** The problems a user can report, in the words the app shows. */
export const REPORT_REASONS: readonly { readonly value: Reason; readonly label: string }[] = [
  { value: 'CLOSED', label: 'It has closed' },
  { value: 'WRONG_LOCATION', label: 'The pin is in the wrong place' },
  { value: 'WRONG_DETAILS', label: 'The name or address is wrong' },
  { value: 'DUPLICATE', label: 'It is on the map twice' },
  { value: 'NOT_A_GYM', label: 'Nobody lifts here' },
];

/** Props for {@link ReportGymScreen}. */
export interface ReportGymScreenProps {
  /** The gym's id, from the route. */
  readonly id: string;
}

/** Reports a problem with a gym to the moderators. */
export function ReportGymScreen({ id }: ReportGymScreenProps) {
  const { colors, spacing, radius } = useTheme();
  const [reason, setReason] = useState<Reason | null>(null);
  const [note, setNote] = useState('');
  const [missingReason, setMissingReason] = useState(false);
  const report = useReportGym(id);

  if (report.isSuccess) {
    return (
      <Screen title="Thanks for the report">
        <Text style={{ color: colors.text, fontSize: 16 }}>A moderator will check it. The map changes once they do.</Text>
        <PrimaryButton label="Done" onPress={() => router.back()} />
      </Screen>
    );
  }

  const submit = () => {
    if (!reason) {
      setMissingReason(true);
      return;
    }
    const trimmed = note.trim();
    report.mutate(trimmed ? { reason, note: trimmed } : { reason });
  };

  return (
    <Screen title="Report a problem" subtitle="What is wrong with this gym?">
      <View accessibilityRole="radiogroup" style={{ gap: spacing.sm }}>
        {REPORT_REASONS.map((choice) => {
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
        value={note}
        onChangeText={setNote}
        multiline
        maxLength={500}
        hint="For example, where the gym really is."
      />
      <FormMessage message={report.isError ? submitMessage(report.error) : null} />
      <PrimaryButton label="Send report" onPress={submit} loading={report.isPending} />
    </Screen>
  );
}

const styles = StyleSheet.create({
  option: { borderWidth: 2 },
});
