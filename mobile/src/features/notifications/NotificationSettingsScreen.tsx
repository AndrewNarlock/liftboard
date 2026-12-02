import { ActivityIndicator, StyleSheet, Switch, Text, View } from 'react-native';

import { FormMessage } from '@/components/FormMessage';
import { Screen } from '@/components/Screen';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { SETTING_LABELS } from './notificationText';
import { useNotificationSettings, useUpdateNotificationSetting } from './useNotifications';

/**
 * One push switch per kind of notification (docs/PLAN.md section 14.7). Switched-off kinds still
 * appear in the notification list; they just don't buzz the phone. Pushes are grouped and capped at
 * five a day either way, and notices from moderators always come through.
 */
export function NotificationSettingsScreen() {
  const { colors, spacing } = useTheme();
  const settings = useNotificationSettings();
  const update = useUpdateNotificationSetting();
  const order = Object.keys(SETTING_LABELS) as (keyof typeof SETTING_LABELS)[];
  const current = new Map((settings.data?.settings ?? []).map((s) => [s.type, s.push]));

  return (
    <Screen title="Push notifications" subtitle="Choose what buzzes your phone.">
      {settings.isPending ? <ActivityIndicator accessibilityLabel="Loading settings" color={colors.primary} /> : null}
      <FormMessage message={settings.isError ? submitMessage(settings.error) : null} />
      {settings.isSuccess
        ? order
            .filter((type) => current.has(type))
            .map((type) => (
              <View key={type} style={[styles.row, { gap: spacing.md }]}>
                <Text style={[styles.label, { color: colors.text }]}>{SETTING_LABELS[type]}</Text>
                <Switch
                  accessibilityLabel={SETTING_LABELS[type]}
                  value={current.get(type) ?? true}
                  disabled={update.isPending}
                  onValueChange={(push) => update.mutate({ type, push })}
                />
              </View>
            ))
        : null}
      <FormMessage message={update.isError ? submitMessage(update.error) : null} />
      <Text style={{ color: colors.textMuted }}>
        You get at most five pushes a day, with things that happen close together grouped into one. Everything still
        shows in your notification list. Notices from moderators can&apos;t be switched off.
      </Text>
    </Screen>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  label: { flex: 1, fontSize: 16 },
});
