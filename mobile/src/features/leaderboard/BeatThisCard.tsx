import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';

import type { BeatThis } from '@/api/schema';
import { PrimaryButton } from '@/components/PrimaryButton';
import { DIVISION_LABELS } from '@/lib/divisions';
import { formatTargetWeight, formatWeight, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { ageGroupLabel, BOARD_LABELS, ordinal } from './labels';
import type { BoardFilters } from './leaderboardApi';
import { useBeatThis } from './useLeaderboard';

/** Props for {@link BeatThisCard}. */
export interface BeatThisCardProps {
  readonly gymId: string;
  /** The board on screen and its filters; the card uses exactly the same ones. */
  readonly filters: BoardFilters;
  readonly unit: WeightUnit;
  /** Shows a button to log a lift here. Left out where lifts cannot be logged, such as a closed gym. */
  readonly onLogLift?: () => void;
}

/**
 * The "Beat this" card, tinted with the board's plate color: the signed-in lifter's place on the
 * board on screen, with the same filters (so "Open" means among everyone, and "My bracket" means
 * their own division, age group and weight class), and what they need to take first place.
 */
export function BeatThisCard({ gymId, filters, unit, onLogLift }: BeatThisCardProps) {
  const { colors, plates } = useTheme();
  const plate = plates[filters.board];
  const { data, isPending, isError } = useBeatThis(gymId, filters);

  return (
    <View accessibilityLabel="Beat this" style={[styles.card, { backgroundColor: plate.tint }]}>
      <Text accessibilityRole="header" style={[styles.title, { color: plate.onTint }]}>
        Beat this
      </Text>
      {isPending ? <ActivityIndicator accessibilityLabel="Loading your target" color={colors.text} /> : null}
      {isError ? <Text style={[styles.text, { color: colors.text }]}>Your target could not be loaded.</Text> : null}
      {data ? <CardBody card={data} unit={unit} muted={plate.onTint} /> : null}
      {onLogLift ? <PrimaryButton label="Log a lift here" size="sm" onPress={onLogLift} /> : null}
    </View>
  );
}

/**
 * Describes the board a card is about.
 *
 * @returns for example `Everyone`, `Men, 30-34` or `Open, 30-34, 83 kg`
 */
export function bracketDescription(bracket: BeatThis['bracket']): string {
  const narrowed = bracket.ageGroup !== undefined || bracket.weightClass !== undefined;
  const parts = [bracket.division === 'OPEN' && !bracket.mine && !narrowed ? 'Everyone' : DIVISION_LABELS[bracket.division]];
  if (bracket.ageGroup) {
    parts.push(ageGroupLabel(bracket.ageGroup));
  }
  if (bracket.weightClass) {
    parts.push(`${bracket.weightClass} kg`);
  }
  return parts.join(', ');
}

function CardBody({ card, unit, muted }: { readonly card: BeatThis; readonly unit: WeightUnit; readonly muted: string }) {
  const { colors } = useTheme();
  const lift = BOARD_LABELS[card.board].toLowerCase();
  const scope = card.bracket.mine ? 'in your bracket' : 'on this board';

  let message: string;
  if (!card.leader) {
    message = card.you
      ? `You hold first place ${scope}.`
      : `Nobody ${scope} has logged a ${lift} here yet. Log one to take first place.`;
  } else if (card.youLead) {
    message =
      card.gapKg != null && card.gapKg > 0
        ? `You lead ${scope} by ${formatWeight(card.gapKg, unit)}.`
        : `You lead ${scope}: the same weight, with more reps.`;
  } else {
    const name = card.leader.lifter.displayName ?? card.leader.lifter.username;
    const set = card.leader.reps != null ? ` × ${card.leader.reps}` : '';
    message = `${name} leads with ${formatWeight(card.leader.scoreKg, unit)}${set}.`;
  }
  const chasing = !card.youLead && card.leader !== undefined;

  return (
    <>
      <View style={styles.row}>
        {card.you ? (
          <View accessible accessibilityLabel={`You are ${ordinal(card.you.rank)} ${scope}`} style={styles.place}>
            <Text style={[styles.rank, { color: colors.text }]}>{ordinal(card.you.rank)}</Text>
            <Text style={[styles.small, { color: muted }]}>{scope}</Text>
          </View>
        ) : null}
        <View style={styles.grow}>
          <Text style={[styles.text, { color: colors.text }]}>{message}</Text>
          {chasing && card.targets.length > 0 ? (
            <Text style={[styles.text, styles.strong, { color: colors.text }]}>
              {joinWithOr(card.targets.map((t) => `${formatTargetWeight(t.weightKg, unit)} × ${t.reps}`))} takes first place.
            </Text>
          ) : null}
          {chasing && card.targets.length === 0 && card.gapKg != null ? (
            <Text style={[styles.text, styles.strong, { color: colors.text }]}>
              Add more than {formatWeight(card.gapKg, unit)} to your total to take first place.
            </Text>
          ) : null}
        </View>
      </View>
      <Text style={[styles.small, { color: muted }]}>
        {card.bracket.mine ? 'Your bracket' : 'Board'}: {bracketDescription(card.bracket)}
      </Text>
      {card.bracket.mine && !card.bracket.weightClass ? (
        <Text style={[styles.small, { color: muted }]}>Record your body weight to compare by weight class.</Text>
      ) : null}
    </>
  );
}

/**
 * Joins choices the way people list them.
 *
 * @returns for example `a`, `a or b`, or `a, b or c`
 */
function joinWithOr(items: readonly string[]): string {
  return items.length <= 1 ? items.join('') : `${items.slice(0, -1).join(', ')} or ${items[items.length - 1]}`;
}

const styles = StyleSheet.create({
  card: { borderRadius: 20, padding: 16, gap: 10 },
  title: { fontSize: 13, fontWeight: '700' },
  row: { flexDirection: 'row', alignItems: 'flex-start', gap: 16 },
  place: { minWidth: 64 },
  rank: { fontSize: 34, lineHeight: 38, fontWeight: '800', letterSpacing: -0.8 },
  grow: { flex: 1, gap: 4 },
  text: { fontSize: 15, lineHeight: 21 },
  strong: { fontWeight: '700' },
  small: { fontSize: 13, lineHeight: 18 },
});
