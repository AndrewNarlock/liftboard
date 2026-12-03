import { useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';

import { ChoiceGroup } from '@/components/ChoiceGroup';
import { Icon } from '@/components/Icon';
import { IconButton } from '@/components/IconButton';
import { PrimaryButton } from '@/components/PrimaryButton';
import { DIVISION_LABELS, type Division } from '@/lib/divisions';
import { submitMessage } from '@/lib/forms';
import type { WeightUnit } from '@/lib/units';
import { useTheme } from '@/theme';

import { BeatThisCard } from './BeatThisCard';
import { BoardRowView } from './BoardRowView';
import { ChampionCard } from './ChampionCard';
import { ageGroupLabel, BOARD_CHOICES, BOARD_LABELS, RANGE_CHOICES, type AgeGroup, type BoardType, type Tier, type TimeRange } from './labels';
import { defaultFilters, type BoardFilters } from './leaderboardApi';
import { LiftPicker } from './LiftPicker';
import { useBoard, useBoardOptions } from './useLeaderboard';

/** Props for {@link GymBoard}. */
export interface GymBoardProps {
  readonly gymId: string;
  readonly unit: WeightUnit;
  /** Called from the "Beat this" card with the board on show. Left out where lifts cannot be logged. */
  readonly onLogLift?: (board: BoardType) => void;
}

/** "Any" in a filter, since choice values are strings. */
const ALL = 'ALL';
/** The "My bracket" choice of the Lifters filter. */
const MINE = 'MINE';
type LiftersChoice = Division | typeof MINE;

/** The boards as plate discs; screen readers hear the full lift names. */
const BOARD_DISCS = BOARD_CHOICES.map((choice) => ({ value: choice.value, label: BOARD_LABELS[choice.value] }));

/** Who a board includes: the open board is everyone; "My bracket" is the viewer's own bracket. */
const LIFTERS_CHOICES: readonly { value: LiftersChoice; label: string }[] = [
  { value: 'OPEN', label: 'Open (everyone)' },
  { value: 'MEN', label: 'Men' },
  { value: 'WOMEN', label: 'Women' },
  { value: MINE, label: 'My bracket' },
];

/**
 * A gym's leaderboard: pick a board from the plate discs, filter it by who it includes (everyone,
 * men, women, or your own bracket), age group, weight class, time range and one-rep sets, see first
 * place on a flashy card, see the "Beat this" card for the same filters, page through the rows, and
 * always see your own rank. Boards rank by the weight lifted (docs/adr/0020). The Verified tab
 * appears only when the server turns that board on (Phase 7).
 */
export function GymBoard({ gymId, unit, onLogLift }: GymBoardProps) {
  const { colors } = useTheme();
  const [filters, setFilters] = useState<BoardFilters>(defaultFilters());
  const [showFilters, setShowFilters] = useState(false);
  const options = useBoardOptions();
  const board = useBoard(gymId, filters);
  const verifiedOn = options.data?.verifiedBoardEnabled === true;

  const update = (changes: Partial<BoardFilters>) => setFilters((current) => ({ ...current, ...changes }));
  const rows = board.data?.pages.flatMap((page) => page.rows) ?? [];
  const viewer = board.data?.pages[0]?.viewer ?? null;
  const viewerShown = viewer !== null && rows.some((row) => row.isViewer);
  const champion = rows[0]?.rank === 1 ? rows[0] : null;
  const weightClasses = options.data?.divisions.find((d) => d.division === (filters.division ?? 'OPEN'))?.weightClasses ?? [];
  const filtered =
    filters.myBracket ||
    filters.division !== null ||
    filters.ageGroup !== null ||
    filters.weightClass !== null ||
    filters.range !== 'ALL_TIME' ||
    filters.singlesOnly;

  const lifters = filters.myBracket ? 'My bracket' : DIVISION_LABELS[filters.division ?? 'OPEN'];
  const chips: readonly FilterChipProps[] = [
    {
      name: 'Lifters',
      value: `${lifters}${!filters.myBracket && filters.weightClass ? `, ${filters.weightClass} kg` : ''}`,
      active: filters.myBracket || filters.division !== null || filters.weightClass !== null,
    },
    ...(filters.myBracket
      ? []
      : [{ name: 'Age group', value: filters.ageGroup ? ageGroupLabel(filters.ageGroup) : 'All ages', active: filters.ageGroup !== null }]),
    {
      name: 'Time',
      value: RANGE_CHOICES.find((r) => r.value === filters.range)?.label ?? 'All time',
      active: filters.range !== 'ALL_TIME',
    },
    ...(filters.singlesOnly ? [{ name: 'Sets', value: '1-rep sets only', active: true }] : []),
  ];

  const chooseLifters = (value: LiftersChoice) =>
    update(
      value === MINE
        ? { myBracket: true, division: null, ageGroup: null, weightClass: null }
        : { myBracket: false, division: value === 'OPEN' ? null : value, weightClass: null },
    );

  return (
    <View style={styles.column}>
      <LiftPicker<BoardType> label="Board" choices={BOARD_DISCS} value={filters.board} onChange={(value) => update({ board: value })} />
      {verifiedOn ? (
        <ChoiceGroup<Tier>
          label="Tier"
          hideLabel
          choices={[
            { value: 'VERIFIED', label: 'Verified' },
            { value: 'UNVERIFIED', label: 'Unverified' },
          ]}
          value={filters.tier}
          onChange={(value) => update({ tier: value })}
        />
      ) : null}

      <View style={styles.filterBar}>
        <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.chips} style={styles.grow}>
          {chips.map((chip) => (
            <FilterChip key={chip.name} {...chip} onPress={() => setShowFilters(true)} />
          ))}
        </ScrollView>
        <IconButton
          icon="sliders"
          variant="filled"
          label={showFilters ? 'Hide filters' : 'Show filters'}
          expanded={showFilters}
          onPress={() => setShowFilters((shown) => !shown)}
        />
      </View>
      {showFilters ? (
        <View style={styles.column}>
          <ChoiceGroup<LiftersChoice>
            label="Lifters"
            choices={LIFTERS_CHOICES}
            value={filters.myBracket ? MINE : (filters.division ?? 'OPEN')}
            onChange={chooseLifters}
          />
          {filters.myBracket ? (
            <Text style={[styles.note, { color: colors.textMuted }]}>
              Lifters in your division, your age group and your weight class. They come from your profile and latest body weight.
            </Text>
          ) : (
            <>
              <ChoiceGroup<string>
                label="Weight class"
                choices={[{ value: ALL, label: 'All' }, ...weightClasses.map((c) => ({ value: c.code, label: c.label }))]}
                value={filters.weightClass ?? ALL}
                onChange={(value) => update({ weightClass: value === ALL ? null : value })}
              />
              <ChoiceGroup<AgeGroup | typeof ALL>
                label="Age group"
                choices={[{ value: ALL, label: 'All' }, ...(options.data?.ageGroups ?? []).map((g) => ({ value: g.value, label: g.label }))]}
                value={filters.ageGroup ?? ALL}
                onChange={(value) => update({ ageGroup: value === ALL ? null : value })}
              />
            </>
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
          {filtered ? (
            <PrimaryButton
              label="Clear filters"
              variant="secondary"
              size="sm"
              onPress={() => setFilters((current) => ({ ...defaultFilters(current.board), tier: current.tier }))}
            />
          ) : null}
        </View>
      ) : null}

      <BeatThisCard gymId={gymId} filters={filters} unit={unit} onLogLift={onLogLift ? () => onLogLift(filters.board) : undefined} />

      {board.isPending ? <ActivityIndicator accessibilityLabel="Loading board" color={colors.text} /> : null}
      {board.isError && !board.data ? (
        <View style={styles.column}>
          <Text style={{ color: colors.danger, fontSize: 15 }}>{submitMessage(board.error)}</Text>
          <PrimaryButton label="Try again" variant="secondary" size="sm" onPress={() => void board.refetch()} />
        </View>
      ) : null}
      {board.isSuccess && rows.length === 0 ? (
        <Text style={[styles.empty, { color: colors.textMuted }]}>No lifts on this board yet. Log one and take first place.</Text>
      ) : null}
      {champion ? <ChampionCard row={champion} unit={unit} board={filters.board} /> : null}
      {rows.length > (champion ? 1 : 0) ? (
        <View>
          {(champion ? rows.slice(1) : rows).map((row) => (
            <BoardRowView key={`${row.rank}-${row.lifter.username}`} row={row} unit={unit} board={filters.board} />
          ))}
        </View>
      ) : null}
      {board.hasNextPage ? (
        <PrimaryButton
          label="Show more"
          variant="secondary"
          size="sm"
          loading={board.isFetchingNextPage}
          onPress={() => void board.fetchNextPage()}
        />
      ) : null}
      {viewer && !viewerShown ? (
        <View style={styles.yourPlace}>
          <Text style={[styles.note, { color: colors.textMuted }]}>Your place</Text>
          <BoardRowView row={viewer} unit={unit} board={filters.board} />
        </View>
      ) : null}
      {verifiedOn ? null : (
        <Text style={[styles.note, { color: colors.textMuted }]}>
          Unverified board: lifts are logged by lifters themselves. Video verification comes later.
        </Text>
      )}
    </View>
  );
}

/** Props for {@link FilterChip}. */
interface FilterChipProps {
  /** What the chip filters, for screen readers, such as "Division". */
  readonly name: string;
  /** The current choice, shown on the chip. */
  readonly value: string;
  /** Whether the filter narrows the board; active chips are solid. */
  readonly active: boolean;
  readonly onPress?: () => void;
}

/** A chip that shows one filter's current choice and opens the filters when tapped. */
function FilterChip({ name, value, active, onPress }: FilterChipProps) {
  const { colors } = useTheme();
  const foreground = active ? colors.onPrimary : colors.text;
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={`${name}: ${value}`}
      onPress={onPress}
      style={({ pressed }) => [styles.chip, { backgroundColor: active ? colors.primary : colors.fill, opacity: pressed ? 0.8 : 1 }]}
    >
      <Text style={[styles.chipText, { color: foreground }]}>{value}</Text>
      <Icon name="chevron-down" color={foreground} size={16} />
    </Pressable>
  );
}

const styles = StyleSheet.create({
  column: { gap: 16 },
  grow: { flex: 1 },
  filterBar: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  chips: { gap: 8, paddingRight: 4 },
  chip: { flexDirection: 'row', alignItems: 'center', gap: 4, minHeight: 44, borderRadius: 22, paddingLeft: 14, paddingRight: 10 },
  chipText: { fontSize: 14, fontWeight: '600' },
  note: { fontSize: 13, lineHeight: 18 },
  empty: { fontSize: 15, lineHeight: 21 },
  yourPlace: { gap: 6 },
});
