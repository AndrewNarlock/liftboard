import { useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import type { Lift } from '@/api/schema';
import { PrimaryButton } from '@/components/PrimaryButton';
import { WeightText } from '@/components/WeightText';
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
  const { colors } = useTheme();
  const history = useLiftHistory(username);
  const lifts = history.data?.pages.flatMap((page) => page.lifts) ?? [];

  return (
    <View style={styles.section}>
      <Text accessibilityRole="header" style={[styles.heading, { color: colors.text }]}>
        Recent lifts
      </Text>
      {history.isPending ? <ActivityIndicator accessibilityLabel="Loading lifts" color={colors.text} /> : null}
      {history.isError ? <Text style={[styles.text, { color: colors.textMuted }]}>{submitMessage(history.error)}</Text> : null}
      {history.isSuccess && lifts.length === 0 ? <Text style={[styles.text, { color: colors.textMuted }]}>No lifts logged yet.</Text> : null}
      {lifts.length > 0 ? (
        <View>
          {lifts.map((lift) => (
            <LiftRow key={lift.id} lift={lift} unit={unit} canDelete={canDelete} />
          ))}
        </View>
      ) : null}
      {history.hasNextPage ? (
        <PrimaryButton
          label="Show more lifts"
          variant="secondary"
          size="sm"
          loading={history.isFetchingNextPage}
          onPress={() => void history.fetchNextPage()}
        />
      ) : null}
    </View>
  );
}

function LiftRow({ lift, unit, canDelete }: { readonly lift: Lift; readonly unit: WeightUnit; readonly canDelete: boolean }) {
  const { colors, plates } = useTheme();
  const [confirming, setConfirming] = useState(false);
  const remove = useDeleteLift();
  const label = `${BOARD_LABELS[lift.liftType]} ${formatWeight(lift.weightKg, unit)} × ${lift.reps}`;
  return (
    <View style={[styles.lift, { borderBottomColor: colors.divider }]}>
      <View style={styles.row}>
        <View style={[styles.dot, { backgroundColor: plates[lift.liftType].color }]} />
        <View style={styles.grow}>
          <Text style={[styles.name, { color: colors.text }]}>{label}</Text>
          <Text style={[styles.meta, { color: colors.textMuted }]}>
            {[day(lift.performedAt), lift.gymName, lift.verificationStatus === 'VERIFIED' ? '✓ Verified' : 'Unverified'].filter(Boolean).join(', ')}
          </Text>
          {lift.note ? <Text style={[styles.note, { color: colors.text }]}>{lift.note}</Text> : null}
        </View>
        <WeightText kg={lift.weightKg} unit={unit} size={16} />
      </View>
      <View style={styles.actions}>
        {canDelete ? (
          confirming ? (
            <>
              <Pressable accessibilityRole="button" accessibilityLabel={`Confirm delete ${label}`} onPress={() => remove.mutate(lift.id)} hitSlop={8}>
                <Text style={[styles.link, { color: colors.danger }]}>{remove.isPending ? 'Deleting…' : 'Delete for good'}</Text>
              </Pressable>
              <Pressable accessibilityRole="button" accessibilityLabel="Keep it" onPress={() => setConfirming(false)} hitSlop={8}>
                <Text style={[styles.link, { color: colors.text }]}>Keep it</Text>
              </Pressable>
            </>
          ) : (
            <Pressable accessibilityRole="button" accessibilityLabel={`Delete ${label}`} onPress={() => setConfirming(true)} hitSlop={8}>
              <Text style={[styles.meta, { color: colors.textMuted }]}>Delete</Text>
            </Pressable>
          )
        ) : (
          <ReportLink targetType="LIFT" targetId={lift.id} accessibilityLabel={`Report ${label}`} />
        )}
      </View>
      {remove.isError ? <Text style={[styles.meta, { color: colors.danger }]}>{submitMessage(remove.error)}</Text> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  section: { gap: 4 },
  heading: { fontSize: 17, fontWeight: '700', marginBottom: 4 },
  text: { fontSize: 15, lineHeight: 21 },
  lift: { gap: 6, paddingVertical: 12, borderBottomWidth: StyleSheet.hairlineWidth },
  row: { flexDirection: 'row', alignItems: 'flex-start', gap: 10 },
  dot: { width: 10, height: 10, borderRadius: 5, marginTop: 6 },
  grow: { flex: 1, minWidth: 0 },
  name: { fontSize: 15, fontWeight: '600' },
  meta: { fontSize: 13, lineHeight: 18 },
  note: { fontSize: 14, lineHeight: 19, marginTop: 2 },
  actions: { flexDirection: 'row', gap: 16, paddingLeft: 20 },
  link: { fontSize: 14, fontWeight: '600' },
});
