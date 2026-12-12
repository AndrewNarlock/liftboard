import { router } from 'expo-router';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';

import type { RoutineSummary } from '@/api/schema';
import { FormMessage } from '@/components/FormMessage';
import { Icon } from '@/components/Icon';
import { IconButton } from '@/components/IconButton';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { TrackerBackBar } from './TrackerBackBar';
import { shortDay } from './trainingForm';
import { useRoutines } from './useTraining';

/**
 * The Routines tab of the tracker (docs/PLAN.md section 19): your routines, each with a Start button
 * and an edit button, how many you have of how many you can have, and a button for a new one. Tapping
 * a routine starts a workout from it.
 */
export function RoutinesScreen() {
  const { colors } = useTheme();
  const { data, error, isPending, refetch, isRefetching } = useRoutines();

  const used = data?.routines.length ?? 0;
  const atLimit = data !== undefined && used >= data.limit;

  return (
    <Screen
      title="Routines"
      subtitle={data ? `${used} of ${data.limit} routines` : undefined}
      topBar={<TrackerBackBar />}
      edges={['top', 'left', 'right']}
      onRefresh={() => void refetch()}
      refreshing={isRefetching}
    >
      {isPending ? <ActivityIndicator accessibilityLabel="Loading your routines" color={colors.text} /> : null}
      {error ? (
        <>
          <FormMessage message={submitMessage(error)} />
          <PrimaryButton label="Try again" onPress={() => void refetch()} variant="secondary" />
        </>
      ) : null}
      {data && data.routines.length === 0 ? (
        <View style={[styles.empty, { backgroundColor: colors.fill }]}>
          <Icon name="clipboard" color={colors.textMuted} size={32} />
          <Text style={[styles.emptyTitle, { color: colors.text }]}>No routines yet</Text>
          <Text style={[styles.emptyText, { color: colors.textMuted }]}>
            A routine is a list of exercises with your sets. Make one, then tap it at the gym to fill in what you lifted.
          </Text>
        </View>
      ) : null}
      {data?.routines.map((routine) => <RoutineCard key={routine.id} routine={routine} />)}
      {data ? (
        <View style={styles.footer}>
          <PrimaryButton
            label="New routine"
            icon="plus"
            disabled={atLimit}
            onPress={() => router.push('/training/routine')}
          />
          {atLimit ? (
            <Text style={[styles.limit, { color: colors.textMuted }]}>
              {data.premium
                ? `You have ${data.limit} routines, the most allowed. Delete one to make another.`
                : `Free accounts can have ${data.limit} routines. Delete one to make another.`}
            </Text>
          ) : null}
        </View>
      ) : null}
    </Screen>
  );
}

function RoutineCard({ routine }: { readonly routine: RoutineSummary }) {
  const { colors, radius } = useTheme();
  const start = () => router.push({ pathname: '/training/workout', params: { routineId: routine.id } });
  const exercises = routine.exerciseNames.join(', ');
  return (
    <View style={[styles.card, { backgroundColor: colors.surface, borderColor: colors.border, borderRadius: radius.md }]}>
      <Pressable accessibilityRole="button" accessibilityLabel={`Start ${routine.name}`} onPress={start} style={styles.cardMain}>
        <Text style={[styles.cardTitle, { color: colors.text }]} numberOfLines={1}>
          {routine.name}
        </Text>
        <Text style={[styles.cardText, { color: colors.textMuted }]} numberOfLines={2}>
          {exercises}
        </Text>
        <Text style={[styles.cardText, { color: colors.textMuted }]}>
          {routine.lastDoneOn ? `Last done ${shortDay(routine.lastDoneOn)}` : 'Not done yet'}
        </Text>
      </Pressable>
      <View style={styles.cardActions}>
        <IconButton
          icon="edit"
          label={`Edit ${routine.name}`}
          onPress={() => router.push({ pathname: '/training/routine', params: { id: routine.id } })}
        />
        <PrimaryButton label="Start" size="sm" onPress={start} />
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  empty: { borderRadius: 18, padding: 20, gap: 8, alignItems: 'center' },
  emptyTitle: { fontSize: 17, fontWeight: '700' },
  emptyText: { fontSize: 15, lineHeight: 21, textAlign: 'center' },
  footer: { gap: 8 },
  limit: { fontSize: 14, lineHeight: 19, textAlign: 'center' },
  card: { borderWidth: StyleSheet.hairlineWidth, padding: 14, flexDirection: 'row', alignItems: 'center', gap: 8 },
  cardMain: { flex: 1, gap: 3, minWidth: 0 },
  cardTitle: { fontSize: 17, fontWeight: '700' },
  cardText: { fontSize: 14, lineHeight: 19 },
  cardActions: { flexDirection: 'row', alignItems: 'center', gap: 4 },
});
