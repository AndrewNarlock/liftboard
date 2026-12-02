import { useMutation, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { ActivityIndicator, Alert, StyleSheet, Switch, Text, View } from 'react-native';

import { ChoiceGroup } from '@/components/ChoiceGroup';
import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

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

/**
 * Settings: units, privacy, download my data, sign out, and delete account. Each switch saves at
 * once. Deleting the account asks for confirmation, then signs out.
 */
export function SettingsScreen() {
  const { colors, spacing } = useTheme();
  const queryClient = useQueryClient();
  const { data: profile } = useMyProfile();
  const update = useUpdateMyProfile();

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
      <Screen>
        <ActivityIndicator accessibilityLabel="Loading settings" color={colors.primary} />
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
    <Screen title="Settings">
      <View style={{ gap: spacing.lg }}>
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
        <SwitchRow
          label="Hide my age group and weight class"
          hint="Others won't see them on boards, and you won't appear on boards filtered by age or weight."
          value={profile.hideBodyStats}
          onChange={(hideBodyStats) => update.mutate({ hideBodyStats })}
        />
        <SwitchRow
          label="Show me on gym leaderboards"
          hint="Boards show your name, picture and best lifts even if only followers can see your profile. Turn this off to stay off every board."
          value={profile.showOnLeaderboards}
          onChange={(showOnLeaderboards) => update.mutate({ showOnLeaderboards })}
        />
        <FormMessage message={error ? submitMessage(error) : null} />
        <View style={{ gap: spacing.md }}>
          <PrimaryButton
            label="Blocked lifters"
            variant="secondary"
            onPress={() => router.push({ pathname: '/people/[kind]', params: { kind: 'blocked' } })}
          />
          <PrimaryButton label="Push notifications" variant="secondary" onPress={() => router.push('/notification-settings')} />
          <PrimaryButton label="Download my data" variant="secondary" onPress={() => exportData.mutate()} loading={exportData.isPending} />
          <PrimaryButton label="Server status" variant="secondary" onPress={() => router.push('/status')} />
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
      </View>
    </Screen>
  );
}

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
  const { colors, spacing } = useTheme();
  return (
    <View style={[styles.row, { gap: spacing.md }]}>
      <View style={styles.grow}>
        <Text style={{ color: colors.text, fontSize: 16 }}>{label}</Text>
        {hint ? <Text style={{ color: colors.textMuted, fontSize: 13 }}>{hint}</Text> : null}
      </View>
      <Switch accessibilityLabel={label} accessibilityHint={hint} value={value} onValueChange={onChange} />
    </View>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', minHeight: 48 },
  grow: { flex: 1 },
});
