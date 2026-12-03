import { useMutation, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { ActivityIndicator, Alert, Pressable, StyleSheet, Switch, Text, View } from 'react-native';

import { ChoiceGroup } from '@/components/ChoiceGroup';
import { FormMessage } from '@/components/FormMessage';
import { Icon } from '@/components/Icon';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { submitMessage } from '@/lib/forms';
import { useTheme, useThemePreference, type ThemePreference } from '@/theme';

import { forgetSession, signOut, signOutEverywhere } from '../auth/sessionManager';
import { shareMyData } from './dataExport';
import { deleteMyAccount } from './profileApi';
import { useMyProfile, useUpdateMyProfile } from './useMyProfile';

const UNITS = [
  { value: 'KG', label: 'Kilograms' },
  { value: 'LB', label: 'Pounds' },
] as const;

const VISIBILITY = [
  { value: 'PUBLIC', label: 'Public' },
  { value: 'FOLLOWERS', label: 'Followers only' },
] as const;

const THEMES = [
  { value: 'system', label: 'System', icon: 'phone' },
  { value: 'light', label: 'Light', icon: 'sun' },
  { value: 'dark', label: 'Dark', icon: 'moon' },
] as const;

/**
 * Settings: theme, units, privacy, blocked lifters, notifications, download my data, sign out, and
 * delete account. Each choice saves at once; the theme is kept on this phone. Deleting the account
 * asks for confirmation, then signs out.
 */
export function SettingsScreen() {
  const { colors } = useTheme();
  const queryClient = useQueryClient();
  const { data: profile } = useMyProfile();
  const update = useUpdateMyProfile();
  const theme = useThemePreference((state) => state.preference);
  const setTheme = useThemePreference((state) => state.setPreference);

  const exportData = useMutation({ mutationFn: () => shareMyData() });
  const signOutAll = useMutation({
    mutationFn: () => signOutEverywhere(),
    onSuccess: () => queryClient.clear(),
  });
  const deleteAccount = useMutation({
    mutationFn: async () => {
      await deleteMyAccount();
      await forgetSession();
    },
    onSuccess: () => queryClient.clear(),
  });

  if (!profile) {
    return (
      <Screen edges={['left', 'right', 'bottom']}>
        <ActivityIndicator accessibilityLabel="Loading settings" color={colors.text} />
      </Screen>
    );
  }

  const confirmDelete = () =>
    Alert.alert(
      'Delete your account?',
      'Your profile and personal data are deleted straight away and you are signed out everywhere. This cannot be undone.',
      [
        { text: 'Cancel', style: 'cancel' },
        { text: 'Delete account', style: 'destructive', onPress: () => deleteAccount.mutate() },
      ],
    );

  const error = update.error ?? exportData.error ?? signOutAll.error ?? deleteAccount.error;
  return (
    <Screen title="Settings" edges={['left', 'right', 'bottom']}>
      <View style={styles.group}>
        <ChoiceGroup<ThemePreference> label="Theme" choices={THEMES} value={theme} onChange={(value) => void setTheme(value)} />
        <Text style={[styles.note, { color: colors.textMuted }]}>System matches your phone&apos;s light or dark setting.</Text>
      </View>
      <ChoiceGroup
        label="Units"
        choices={UNITS}
        value={profile.unitPreference}
        onChange={(unitPreference) => update.mutate({ unitPreference })}
      />
      <ChoiceGroup
        label="Who can see your lifts and posts"
        choices={VISIBILITY}
        value={profile.profileVisibility}
        onChange={(profileVisibility) => update.mutate({ profileVisibility })}
      />
      <View style={[styles.list, { borderTopColor: colors.divider }]}>
        <SwitchRow
          label="Show me on gym leaderboards"
          hint="Boards show your name, picture and best lifts even if only followers can see your profile. Turn this off to stay off every board."
          value={profile.showOnLeaderboards}
          onChange={(showOnLeaderboards) => update.mutate({ showOnLeaderboards })}
        />
        <SwitchRow
          label="Hide my age group and weight class"
          hint="Others won't see them on boards, and you won't appear on boards filtered by age or weight."
          value={profile.hideBodyStats}
          onChange={(hideBodyStats) => update.mutate({ hideBodyStats })}
        />
      </View>
      <FormMessage message={error ? submitMessage(error) : null} />
      <View style={[styles.list, { borderTopColor: colors.divider }]}>
        <LinkRow label="Blocked lifters" onPress={() => router.push({ pathname: '/people/[kind]', params: { kind: 'blocked' } })} />
        <LinkRow label="Push notifications" onPress={() => router.push('/notification-settings')} />
        <LinkRow label="Download my data" onPress={() => exportData.mutate()} busy={exportData.isPending} />
        <LinkRow label="Server status" onPress={() => router.push('/status')} />
      </View>
      <View style={styles.group}>
        <PrimaryButton
          label="Log out"
          variant="secondary"
          onPress={() => {
            void signOut().then(() => queryClient.clear());
          }}
        />
        <PrimaryButton label="Log out on all devices" variant="secondary" onPress={() => signOutAll.mutate()} loading={signOutAll.isPending} />
        <PrimaryButton label="Delete account" variant="danger" onPress={confirmDelete} loading={deleteAccount.isPending} />
      </View>
    </Screen>
  );
}

/** A setting that is on or off, with its explanation under it. */
function SwitchRow({
  label,
  hint,
  value,
  onChange,
}: {
  readonly label: string;
  readonly hint?: string;
  readonly value: boolean;
  readonly onChange: (v: boolean) => void;
}) {
  const { colors, isDark } = useTheme();
  return (
    <View style={[styles.row, { borderBottomColor: colors.divider }]}>
      <View style={styles.grow}>
        <Text style={[styles.rowLabel, { color: colors.text }]}>{label}</Text>
        {hint ? <Text style={[styles.note, { color: colors.textMuted }]}>{hint}</Text> : null}
      </View>
      <Switch
        accessibilityLabel={label}
        accessibilityHint={hint}
        value={value}
        onValueChange={onChange}
        trackColor={{ false: colors.border, true: colors.primary }}
        thumbColor={value ? colors.onPrimary : isDark ? colors.textMuted : '#FFFFFF'}
        ios_backgroundColor={colors.border}
      />
    </View>
  );
}

/** A row that opens another screen or starts an action. */
function LinkRow({ label, onPress, busy = false }: { readonly label: string; readonly onPress: () => void; readonly busy?: boolean }) {
  const { colors } = useTheme();
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={label}
      accessibilityState={{ busy, disabled: busy }}
      disabled={busy}
      onPress={onPress}
      style={({ pressed }) => [styles.row, { borderBottomColor: colors.divider, opacity: pressed ? 0.6 : 1 }]}
    >
      <Text style={[styles.rowLabel, styles.grow, { color: colors.text }]}>{label}</Text>
      {busy ? <ActivityIndicator color={colors.textMuted} /> : <Icon name="chevron-right" color={colors.textMuted} size={20} />}
    </Pressable>
  );
}

const styles = StyleSheet.create({
  group: { gap: 10 },
  list: { borderTopWidth: StyleSheet.hairlineWidth },
  row: { flexDirection: 'row', alignItems: 'center', gap: 16, minHeight: 56, paddingVertical: 12, borderBottomWidth: StyleSheet.hairlineWidth },
  grow: { flex: 1 },
  rowLabel: { fontSize: 16 },
  note: { fontSize: 13, lineHeight: 18, marginTop: 2 },
});
