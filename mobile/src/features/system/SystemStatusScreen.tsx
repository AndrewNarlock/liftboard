import { ActivityIndicator, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';

import type { ApiFailure } from '@/api/errors';
import type { HealthResponse } from '@/api/schema';
import { PrimaryButton } from '@/components/PrimaryButton';
import { apiBaseUrl } from '@/lib/config';
import { useTheme, type Theme } from '@/theme';

import { useHealth } from './useHealth';

/** What to tell the user for each kind of failure. Never shows raw technical errors. */
export function describeFailure(failure: ApiFailure): { title: string; message: string } {
  switch (failure.kind) {
    case 'network':
      return {
        title: "Can't reach the server",
        message: 'Check your internet connection and try again.',
      };
    case 'timeout':
      return {
        title: 'The server is slow to respond',
        message: 'This is usually temporary. Please try again.',
      };
    case 'api':
      return failure.code === 'SERVICE_UNAVAILABLE'
        ? {
            title: 'LiftBoard is temporarily unavailable',
            message: "We're working on it. Please try again in a few minutes.",
          }
        : {
            title: 'Something went wrong',
            message: 'Please try again.',
          };
  }
}

/**
 * Shows whether the app can reach the LiftBoard backend.
 *
 * This is the Phase 0 screen: it proves the whole chain works, from the phone through the typed
 * API client to the backend and its database. It handles every state: loading, connected, and
 * each kind of failure, with a way to retry.
 */
export function SystemStatusScreen() {
  const theme = useTheme();
  const { data, error, isPending, isFetching, refetch } = useHealth();
  const { colors, spacing } = theme;

  return (
    <SafeAreaView style={[styles.fill, { backgroundColor: colors.background }]}>
      <ScrollView contentContainerStyle={[styles.content, { padding: spacing.lg, gap: spacing.lg }]}>
        <View style={{ gap: spacing.xs }}>
          <Text accessibilityRole="header" style={[styles.title, { color: colors.text }]}>
            LiftBoard
          </Text>
          <Text style={[styles.subtitle, { color: colors.textMuted }]}>Server status</Text>
        </View>

        {isPending ? (
          <View accessibilityLabel="Checking the server" accessibilityRole="progressbar" style={styles.center}>
            <ActivityIndicator color={colors.primary} size="large" />
            <Text style={[styles.body, { color: colors.textMuted, marginTop: spacing.md }]}>
              Checking the server…
            </Text>
          </View>
        ) : error ? (
          <FailureCard failure={error} theme={theme} />
        ) : (
          <ConnectedCard health={data} theme={theme} />
        )}

        {!isPending && (
          <PrimaryButton
            disabled={isFetching}
            label={isFetching ? 'Checking…' : error ? 'Try again' : 'Check again'}
            onPress={() => void refetch()}
          />
        )}

        {__DEV__ && (
          <Text selectable style={[styles.caption, { color: colors.textMuted }]}>
            Development build · API: {apiBaseUrl}
          </Text>
        )}
      </ScrollView>
    </SafeAreaView>
  );
}

function ConnectedCard({ health, theme }: { health: HealthResponse; theme: Theme }) {
  const { colors } = theme;
  return (
    <Card theme={theme}>
      <Text accessibilityLiveRegion="polite" style={[styles.cardTitle, { color: colors.success }]}>
        Connected
      </Text>
      <Row label="Server version" theme={theme} value={health.version} />
      <Row label="Server time" theme={theme} value={formatServerTime(health.serverTime)} />
    </Card>
  );
}

function FailureCard({ failure, theme }: { failure: ApiFailure; theme: Theme }) {
  const { colors } = theme;
  const { title, message } = describeFailure(failure);
  return (
    <Card theme={theme}>
      <Text accessibilityLiveRegion="assertive" accessibilityRole="alert" style={[styles.cardTitle, { color: colors.danger }]}>
        {title}
      </Text>
      <Text style={[styles.body, { color: colors.text }]}>{message}</Text>
      {failure.requestId ? (
        <Text selectable style={[styles.caption, { color: colors.textMuted }]}>
          Reference: {failure.requestId}
        </Text>
      ) : null}
    </Card>
  );
}

function Card({ children, theme }: { children: React.ReactNode; theme: Theme }) {
  const { colors, spacing, radius } = theme;
  return (
    <View
      style={{
        backgroundColor: colors.surface,
        borderColor: colors.border,
        borderRadius: radius.md,
        borderWidth: StyleSheet.hairlineWidth,
        gap: spacing.sm,
        padding: spacing.md,
      }}
    >
      {children}
    </View>
  );
}

function Row({ label, value, theme }: { label: string; value: string; theme: Theme }) {
  const { colors } = theme;
  return (
    <View accessible accessibilityLabel={`${label}: ${value}`} style={styles.row}>
      <Text style={[styles.body, { color: colors.textMuted }]}>{label}</Text>
      <Text style={[styles.body, styles.value, { color: colors.text }]}>{value}</Text>
    </View>
  );
}

/** Shows the server's time in the phone's own language and time zone; falls back to the raw value. */
export function formatServerTime(iso: string): string {
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? iso : date.toLocaleString();
}

const styles = StyleSheet.create({
  fill: { flex: 1 },
  content: { flexGrow: 1 },
  center: { alignItems: 'center', paddingVertical: 48 },
  title: { fontSize: 32, fontWeight: '700' },
  subtitle: { fontSize: 16 },
  cardTitle: { fontSize: 20, fontWeight: '700' },
  body: { fontSize: 16, lineHeight: 22 },
  caption: { fontSize: 13, lineHeight: 18 },
  row: { flexDirection: 'row', justifyContent: 'space-between', gap: 16 },
  value: { flexShrink: 1, textAlign: 'right', fontWeight: '500' },
});
