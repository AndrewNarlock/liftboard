import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';

import type { BeatThis } from '@/api/schema';
import { DIVISION_LABELS } from '@/lib/divisions';
import { formatTargetWeight, formatWeight, type WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { ageGroupLabel, BOARD_LABELS, type BoardType, type Tier } from './labels';
import { useBeatThis } from './useLeaderboard';

/** Props for {@link BeatThisCard}. */
export interface BeatThisCardProps {
  readonly gymId: string;
  readonly board: BoardType;
  readonly tier: Tier;
  readonly unit: WeightUnit;
}

/**
 * The "Beat this" card: the number the signed-in lifter needs to take first place in their own
 * bracket (division, age group and weight class) on this board.
 */
export function BeatThisCard({ gymId, board, tier, unit }: BeatThisCardProps) {
  const { colors, spacing, radius } = useTheme();
  const { data, isPending, isError } = useBeatThis(gymId, board, tier);

  return (
    <View
      accessibilityLabel="Beat this"
      style={[styles.card, { borderColor: colors.primary, borderRadius: radius.md, padding: spacing.md, gap: spacing.xs, backgroundColor: colors.surface }]}
    >
      <Text accessibilityRole="header" style={[styles.title, { color: colors.text }]}>
        Beat this
      </Text>
      {isPending ? <ActivityIndicator accessibilityLabel="Loading your target" color={colors.primary} /> : null}
      {isError ? <Text style={{ color: colors.textMuted }}>Your target could not be loaded.</Text> : null}
      {data ? <CardBody card={data} unit={unit} /> : null}
    </View>
  );
}

function CardBody({ card, unit }: { readonly card: BeatThis; readonly unit: WeightUnit }) {
  const { colors } = useTheme();
  const lift = BOARD_LABELS[card.board].toLowerCase();
  const bracket = [DIVISION_LABELS[card.bracket.division], ageGroupLabel(card.bracket.ageGroup)];
  if (card.bracket.weightClass) {
    bracket.push(`${card.bracket.weightClass} kg`);
  }
  const muted = { color: colors.textMuted, fontSize: 13 };
  const text = { color: colors.text, fontSize: 15 };

  let message: string;
  if (!card.leader) {
    message = card.you
      ? `You hold first place in your bracket.`
      : `Nobody in your bracket has logged a ${lift} here yet. Log one to take first place.`;
  } else if (card.youLead) {
    message = `You lead your bracket by ${formatWeight(card.gapKg ?? 0, unit)}.`;
  } else {
    const name = card.leader.lifter.displayName ?? card.leader.lifter.username;
    message = `${name} leads with ${formatWeight(card.leader.scoreKg, unit)}.`;
  }

  return (
    <>
      <Text style={muted}>Your bracket: {bracket.join(' · ')}</Text>
      {!card.bracket.weightClass ? <Text style={muted}>Record your body weight to compare by weight class.</Text> : null}
      <Text style={text}>{message}</Text>
      {!card.youLead && card.leader && card.targets.length > 0 ? (
        <Text style={[text, styles.targets]}>
          To take first place: {card.targets.map((t) => `${t.reps} × ${formatTargetWeight(t.weightKg, unit)}`).join(' · ')}
        </Text>
      ) : null}
      {!card.youLead && card.leader && card.targets.length === 0 && card.gapKg != null ? (
        <Text style={[text, styles.targets]}>Add more than {formatWeight(card.gapKg, unit)} to your total to take first place.</Text>
      ) : null}
    </>
  );
}

const styles = StyleSheet.create({
  card: { borderWidth: 2 },
  title: { fontSize: 18, fontWeight: '700' },
  targets: { fontWeight: '600' },
});
