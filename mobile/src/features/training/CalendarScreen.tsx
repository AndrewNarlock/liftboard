import { router } from 'expo-router';
import { useMemo, useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import { FormMessage } from '@/components/FormMessage';
import { IconButton } from '@/components/IconButton';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { TrackerBackBar } from './TrackerBackBar';
import { addMonths, dayTitle, localDay, monthGrid, monthOf, monthTitle, WEEKDAY_INITIALS } from './trainingForm';
import { useCalendar } from './useTraining';

/**
 * The Calendar tab of the tracker (docs/PLAN.md section 19): one month, the current one first, with
 * arrows to move between months. Days with a workout are filled in; tapping one shows what was lifted.
 */
export function CalendarScreen({ today = localDay() }: { readonly today?: string }) {
  const { colors } = useTheme();
  const [month, setMonth] = useState(monthOf(today));
  const { data, error, isPending, refetch, isRefetching } = useCalendar(month);

  const counts = useMemo(() => {
    const byDay = new Map<string, number>();
    for (const workout of data?.workouts ?? []) {
      byDay.set(workout.performedOn, (byDay.get(workout.performedOn) ?? 0) + 1);
    }
    return byDay;
  }, [data]);
  const weeks = useMemo(() => monthGrid(month), [month]);
  const total = data?.workouts.length ?? 0;

  return (
    <Screen
      title="Calendar"
      topBar={<TrackerBackBar />}
      edges={['top', 'left', 'right']}
      onRefresh={() => void refetch()}
      refreshing={isRefetching}
    >
      <View style={styles.monthRow}>
        <IconButton icon="chevron-left" label="Previous month" onPress={() => setMonth(addMonths(month, -1))} />
        <Text accessibilityRole="header" style={[styles.monthTitle, { color: colors.text }]}>
          {monthTitle(month)}
        </Text>
        <IconButton icon="chevron-right" label="Next month" onPress={() => setMonth(addMonths(month, 1))} />
      </View>

      <View style={styles.grid}>
        <View style={styles.week}>
          {WEEKDAY_INITIALS.map((initial, i) => (
            <Text key={i} style={[styles.weekday, { color: colors.textMuted }]}>
              {initial}
            </Text>
          ))}
        </View>
        {weeks.map((week, w) => (
          <View key={w} style={styles.week}>
            {week.map((day, d) => {
              if (!day) {
                return <View key={d} style={styles.cell} />;
              }
              const count = counts.get(day) ?? 0;
              const isToday = day === today;
              const label = `${dayTitle(day)}${count > 0 ? `, ${count === 1 ? '1 workout' : `${count} workouts`}` : ''}`;
              return (
                <Pressable
                  key={d}
                  accessibilityRole="button"
                  accessibilityLabel={label}
                  accessibilityState={{ disabled: count === 0 }}
                  disabled={count === 0}
                  onPress={() => router.push({ pathname: '/training/day', params: { date: day } })}
                  style={styles.cell}
                >
                  <View
                    style={[
                      styles.dayCircle,
                      count > 0 && { backgroundColor: colors.primary },
                      isToday && count === 0 && { borderWidth: 2, borderColor: colors.text },
                    ]}
                  >
                    <Text
                      style={[
                        styles.dayText,
                        { color: count > 0 ? colors.onPrimary : colors.text, fontWeight: count > 0 || isToday ? '700' : '400' },
                      ]}
                    >
                      {Number(day.slice(8))}
                    </Text>
                  </View>
                  {count > 1 ? <Text style={[styles.multi, { color: colors.textMuted }]}>{count}×</Text> : null}
                </Pressable>
              );
            })}
          </View>
        ))}
      </View>

      {isPending ? <ActivityIndicator accessibilityLabel="Loading your workouts" color={colors.text} /> : null}
      {error ? (
        <>
          <FormMessage message={submitMessage(error)} />
          <PrimaryButton label="Try again" onPress={() => void refetch()} variant="secondary" />
        </>
      ) : null}
      {data ? (
        <Text style={[styles.summary, { color: colors.textMuted }]}>
          {total === 0
            ? 'No workouts this month. Finish a routine to see it here.'
            : `${total === 1 ? '1 workout' : `${total} workouts`} this month. Tap a filled day to see it.`}
        </Text>
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  monthRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  monthTitle: { fontSize: 20, fontWeight: '700' },
  grid: { gap: 4 },
  week: { flexDirection: 'row' },
  weekday: { flex: 1, textAlign: 'center', fontSize: 13, fontWeight: '600', paddingBottom: 4 },
  cell: { flex: 1, alignItems: 'center', minHeight: 52, paddingTop: 2 },
  dayCircle: { width: 40, height: 40, borderRadius: 20, alignItems: 'center', justifyContent: 'center' },
  dayText: { fontSize: 16 },
  multi: { fontSize: 11, fontWeight: '600' },
  summary: { fontSize: 14, lineHeight: 19, textAlign: 'center' },
});
