import { useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import type { Lift } from '@/api/schema';
import { PrimaryButton } from '@/components/PrimaryButton';
import { submitMessage } from '@/lib/forms';
import { formatWeight, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { BOARD_LABELS } from '../leaderboard/labels';
import { ReportLink } from '../safety/ReportLink';

import { useDeleteLift, useLiftHistory } from './useLifts';

/** Props for {@link LiftHistory}. */
export interface LiftHistoryProps {
  readonly username: string;
  readonly unit: WeightUnit;
  /** Shows a delete button on each lift; only for the owner. */
  readonly canDelete: boolean;
}

/** A lift's day, for example `27 Nov 2026`. */
function day(iso: string): string {
  const date = new Date(iso);
  const names = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  return `${date.getDate()} ${names[date.getMonth()]} ${date.getFullYear()}`;
}

/** A user's lifts, newest first, a page at a time. The owner can delete a lift after confirming. */
export function LiftHistory({ username, unit, canDelete }: LiftHistoryProps) {
  const { colors, spacing, radius } = useTheme();
  const history = useLiftHistory(username);
  const lifts = history.data?.pages.flatMap((page) => page.lifts) ?? [];

  return (
    <View style={[styles.card, { borderColor: colors.border, borderRadius: radius.md, padding: spacing.md, gap: spacing.sm, backgroundColor: colors.surface }]}>
      <Text accessibilityRole="header" style={[styles.heading, { color: colors.text }]}>
        Recent lifts
      </Text>
      {history.isPending ? <ActivityIndicator accessibilityLabel="Loading lifts" color={colors.primary} /> : null}
      {history.isError ? <Text style={{ color: colors.textMuted }}>{submitMessage(history.error)}</Text> : null}
      {history.isSuccess && lifts.length === 0 ? <Text style={{ color: colors.textMuted }}>No lifts logged yet.</Text> : null}
      {lifts.map((lift) => (
        <LiftRow key={lift.id} lift={lift} unit={unit} canDelete={canDelete} />
      ))}
      {history.hasNextPage ? (
        <PrimaryButton label="Show more lifts" variant="secondary" loading={history.isFetchingNextPage} onPress={() => void history.fetchNextPage()} />
      ) : null}
    </View>
  );
}

function LiftRow({ lift, unit, canDelete }: { readonly lift: Lift; readonly unit: WeightUnit; readonly canDelete: boolean }) {
  const { colors, spacing } = useTheme();
  const [confirming, setConfirming] = useState(false);
  const remove = useDeleteLift();
  const label = `${BOARD_LABELS[lift.liftType]} ${formatWeight(lift.weightKg, unit)} × ${lift.reps}`;
  return (
    <View style={{ gap: spacing.xs }}>
      <View style={styles.row}>
        <View style={styles.shrink}>
          <Text style={{ color: colors.text, fontWeight: '600' }}>{label}</Text>
          <Text style={{ color: colors.textMuted, fontSize: 12 }}>
            {[day(lift.performedAt), lift.gymName, lift.verificationStatus === 'VERIFIED' ? '✓ Verified' : 'Unverified']
              .filter(Boolean)
              .join(' · ')}
          </Text>
          {lift.note ? <Text style={{ color: colors.text, fontSize: 13 }}>{lift.note}</Text> : null}
        </View>
        <Text style={{ color: colors.text, fontWeight: '700' }}>{formatWeight(lift.e1rmKg, unit)}</Text>
      </View>
      {canDelete ? (
        <View style={[styles.actions, { gap: spacing.md }]}>
          {confirming ? (
            <>
              <Pressable accessibilityRole="button" accessibilityLabel={`Confirm delete ${label}`} onPress={() => remove.mutate(lift.id)} hitSlop={8}>
                <Text style={{ color: colors.danger, fontWeight: '600' }}>{remove.isPending ? 'Deleting…' : 'Delete for good'}</Text>
              </Pressable>
              <Pressable accessibilityRole="button" accessibilityLabel="Keep it" onPress={() => setConfirming(false)} hitSlop={8}>
                <Text style={{ color: colors.primary }}>Keep it</Text>
              </Pressable>
            </>
          ) : (
            <Pressable accessibilityRole="button" accessibilityLabel={`Delete ${label}`} onPress={() => setConfirming(true)} hitSlop={8}>
              <Text style={{ color: colors.textMuted, fontSize: 13 }}>Delete</Text>
            </Pressable>
          )}
        </View>
      ) : (
        <View style={styles.actions}>
          <ReportLink targetType="LIFT" targetId={lift.id} accessibilityLabel={`Report ${label}`} />
        </View>
      )}
      {remove.isError ? <Text style={{ color: colors.danger, fontSize: 13 }}>{submitMessage(remove.error)}</Text> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  card: { borderWidth: 1 },
  heading: { fontSize: 18, fontWeight: '700' },
  row: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'flex-start', gap: 8 },
  shrink: { flexShrink: 1 },
  actions: { flexDirection: 'row' },
});
