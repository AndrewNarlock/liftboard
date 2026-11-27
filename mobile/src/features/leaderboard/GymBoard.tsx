import { useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import { ChoiceGroup } from '@/components/ChoiceGroup';
import { PrimaryButton } from '@/components/PrimaryButton';
import { DIVISION_LABELS, DIVISIONS, type Division } from '@/lib/divisions';
import { submitMessage } from '@/lib/forms';
import type { WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { BeatThisCard } from './BeatThisCard';
import { BoardRowView } from './BoardRowView';
import { ageGroupLabel, BOARD_CHOICES, BOARD_LABELS, RANGE_CHOICES, type AgeGroup, type BoardType, type Tier, type TimeRange } from './labels';
import { defaultFilters, type BoardFilters } from './leaderboardApi';
import { useBoard, useBoardOptions } from './useLeaderboard';

/** Props for {@link GymBoard}. */
export interface GymBoardProps {
  readonly gymId: string;
  readonly unit: WeightUnit;
}

/** "Any" in a filter, since choice values are strings. */
const ALL = 'ALL';

/**
 * A gym's leaderboard: pick a board, filter it by division, age group, weight class, time range and
 * one-rep sets, see the "Beat this" card, page through the rows, and always see your own rank.
 * The Verified tab appears only when the server turns that board on (Phase 7).
 */
export function GymBoard({ gymId, unit }: GymBoardProps) {
  const { colors, spacing } = useTheme();
  const [filters, setFilters] = useState<BoardFilters>(defaultFilters());
  const [showFilters, setShowFilters] = useState(false);
  const options = useBoardOptions();
  const board = useBoard(gymId, filters);

  const update = (changes: Partial<BoardFilters>) => setFilters((current) => ({ ...current, ...changes }));
  const rows = board.data?.pages.flatMap((page) => page.rows) ?? [];
  const viewer = board.data?.pages[0]?.viewer ?? null;
  const viewerShown = viewer !== null && rows.some((row) => row.isViewer);
  const weightClasses = filters.division
    ? (options.data?.divisions.find((d) => d.division === filters.division)?.weightClasses ?? [])
    : [];
  const activeFilters = [
    filters.division ? DIVISION_LABELS[filters.division] : null,
    filters.ageGroup ? ageGroupLabel(filters.ageGroup) : null,
    filters.weightClass ? `${filters.weightClass} kg` : null,
    filters.range !== 'ALL_TIME' ? RANGE_CHOICES.find((r) => r.value === filters.range)?.label : null,
    filters.singlesOnly ? 'Singles' : null,
  ].filter(Boolean);

  return (
    <View style={{ gap: spacing.md }}>
      <ChoiceGroup<BoardType> label="Board" choices={BOARD_CHOICES} value={filters.board} onChange={(value) => update({ board: value })} />
      {options.data?.verifiedBoardEnabled ? (
        <ChoiceGroup<Tier>
          label="Tier"
          choices={[
            { value: 'VERIFIED', label: 'Verified' },
            { value: 'UNVERIFIED', label: 'Unverified' },
          ]}
          value={filters.tier}
          onChange={(value) => update({ tier: value })}
        />
      ) : (
        <Text style={{ color: colors.textMuted, fontSize: 13 }}>
          Unverified board: lifts are logged by lifters themselves. Video verification comes later.
        </Text>
      )}
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={showFilters ? 'Hide filters' : 'Show filters'}
        accessibilityState={{ expanded: showFilters }}
        onPress={() => setShowFilters((shown) => !shown)}
        hitSlop={8}
      >
        <Text style={{ color: colors.primary, fontWeight: '600' }}>
          {showFilters ? 'Hide filters' : 'Filters'}
          {activeFilters.length > 0 ? `: ${activeFilters.join(' · ')}` : ''}
        </Text>
      </Pressable>
      {showFilters ? (
        <View style={{ gap: spacing.md }}>
          <ChoiceGroup<Division | typeof ALL>
            label="Division"
            choices={[{ value: ALL, label: 'All' }, ...DIVISIONS]}
            value={filters.division ?? ALL}
            onChange={(value) => update({ division: value === ALL ? null : value, weightClass: null })}
          />
          <ChoiceGroup<AgeGroup | typeof ALL>
            label="Age group"
            choices={[{ value: ALL, label: 'All' }, ...(options.data?.ageGroups ?? []).map((g) => ({ value: g.value, label: g.label }))]}
            value={filters.ageGroup ?? ALL}
            onChange={(value) => update({ ageGroup: value === ALL ? null : value })}
          />
          {filters.division ? (
            <ChoiceGroup<string>
              label="Weight class"
              choices={[{ value: ALL, label: 'All' }, ...weightClasses.map((c) => ({ value: c.code, label: c.label }))]}
              value={filters.weightClass ?? ALL}
              onChange={(value) => update({ weightClass: value === ALL ? null : value })}
            />
          ) : (
            <Text style={{ color: colors.textMuted, fontSize: 13 }}>Pick a division to filter by weight class.</Text>
          )}
          <ChoiceGroup<TimeRange> label="Time" choices={RANGE_CHOICES} value={filters.range} onChange={(value) => update({ range: value })} />
          <ChoiceGroup<'ANY' | 'SINGLES'>
            label="Sets"
            choices={[
              { value: 'ANY', label: 'Any reps' },
              { value: 'SINGLES', label: '1-rep sets only' },
            ]}
            value={filters.singlesOnly ? 'SINGLES' : 'ANY'}
            onChange={(value) => update({ singlesOnly: value === 'SINGLES' })}
          />
        </View>
      ) : null}

      <BeatThisCard gymId={gymId} board={filters.board} tier={filters.tier} unit={unit} />

      <Text accessibilityRole="header" style={[styles.heading, { color: colors.text }]}>
        {BOARD_LABELS[filters.board]} board
      </Text>
      {board.isPending ? <ActivityIndicator accessibilityLabel="Loading board" color={colors.primary} /> : null}
      {board.isError && !board.data ? (
        <View style={{ gap: spacing.sm }}>
          <Text style={{ color: colors.danger }}>{submitMessage(board.error)}</Text>
          <PrimaryButton label="Try again" variant="secondary" onPress={() => void board.refetch()} />
        </View>
      ) : null}
      {board.isSuccess && rows.length === 0 ? (
        <Text style={{ color: colors.textMuted }}>No lifts on this board yet. Log one and take first place.</Text>
      ) : null}
      <View style={{ gap: spacing.sm }}>
        {rows.map((row) => (
          <BoardRowView key={`${row.rank}-${row.lifter.username}`} row={row} unit={unit} />
        ))}
      </View>
      {board.hasNextPage ? (
        <PrimaryButton
          label="Show more"
          variant="secondary"
          loading={board.isFetchingNextPage}
          onPress={() => void board.fetchNextPage()}
        />
      ) : null}
      {viewer && !viewerShown ? (
        <View style={{ gap: spacing.xs }}>
          <Text style={{ color: colors.textMuted, fontSize: 13 }}>Your place</Text>
          <BoardRowView row={viewer} unit={unit} />
        </View>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  heading: { fontSize: 20, fontWeight: '700' },
});
