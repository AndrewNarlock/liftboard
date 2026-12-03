import type { ReactNode } from 'react';
import { KeyboardAvoidingView, Platform, RefreshControl, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView, type Edge } from 'react-native-safe-area-context';

import { useTheme } from '@/theme';

/** Props for {@link Screen}. */
export interface ScreenProps {
  /** The screen's heading, announced as a header. */
  readonly title?: string;
  /** A line under the heading. */
  readonly subtitle?: string;
  /** Buttons at the right of the heading, such as icon buttons. */
  readonly actions?: ReactNode;
  /** A bar that stays above the scrolling content, such as a sheet's Cancel button and title. */
  readonly topBar?: ReactNode;
  /** Turns on pull to refresh, for screens that show content that changes, such as the feed. */
  readonly onRefresh?: () => void;
  /** Whether a refresh started by pulling is still running. */
  readonly refreshing?: boolean;
  /**
   * Which edges get safe-area padding. Screens under a navigation header leave out `top`; screens in
   * a tab leave out `bottom`, where the tab bar is.
   */
  readonly edges?: readonly Edge[];
  /** The content. */
  readonly children: ReactNode;
}

/**
 * The frame every screen uses: safe areas, scrolling, the keyboard kept out of the way of inputs,
 * and consistent padding.
 */
export function Screen({
  title,
  subtitle,
  actions,
  topBar,
  onRefresh,
  refreshing = false,
  edges = ['top', 'bottom', 'left', 'right'],
  children,
}: ScreenProps) {
  const { colors, spacing } = useTheme();
  return (
    <SafeAreaView edges={edges} style={[styles.fill, { backgroundColor: colors.background }]}>
      {topBar}
      <KeyboardAvoidingView style={styles.fill} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
        <ScrollView
          keyboardShouldPersistTaps="handled"
          refreshControl={onRefresh ? <RefreshControl refreshing={refreshing} onRefresh={onRefresh} tintColor={colors.textMuted} /> : undefined}
          contentContainerStyle={{ paddingHorizontal: spacing.md, paddingTop: spacing.sm, paddingBottom: spacing.xl, gap: 20 }}
        >
          {title || actions ? (
            <View style={styles.titleRow}>
              <View style={[styles.grow, { gap: spacing.xs }]}>
                {title ? (
                  <Text accessibilityRole="header" style={[styles.title, { color: colors.text }]}>
                    {title}
                  </Text>
                ) : null}
                {subtitle ? <Text style={[styles.subtitle, { color: colors.textMuted }]}>{subtitle}</Text> : null}
              </View>
              {actions ? <View style={styles.actions}>{actions}</View> : null}
            </View>
          ) : null}
          {children}
        </ScrollView>
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  fill: { flex: 1 },
  titleRow: { flexDirection: 'row', alignItems: 'flex-start', gap: 8 },
  grow: { flex: 1 },
  actions: { flexDirection: 'row', alignItems: 'center', marginRight: -8 },
  title: { fontSize: 28, lineHeight: 34, fontWeight: '700', letterSpacing: -0.4 },
  subtitle: { fontSize: 15, lineHeight: 20 },
});
