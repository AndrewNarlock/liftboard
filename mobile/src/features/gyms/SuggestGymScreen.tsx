import { router } from 'expo-router';
import { useState } from 'react';
import { Text } from 'react-native';

import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { serverFieldErrors, submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import type { LatLng } from './gymsApi';
import { useSuggestGym } from './useGyms';

/** Props for {@link SuggestGymScreen}. */
export interface SuggestGymScreenProps {
  /** Where the gym is: the centre of the map the user came from, or `null` if unknown. */
  readonly position: LatLng | null;
}

/**
 * Suggests a gym that is missing from the map. The gym is placed at the centre of the map the user
 * was looking at; a moderator checks it before it appears.
 */
export function SuggestGymScreen({ position }: SuggestGymScreenProps) {
  const { colors } = useTheme();
  const [name, setName] = useState('');
  const [address, setAddress] = useState('');
  const [note, setNote] = useState('');
  const [nameMissing, setNameMissing] = useState(false);
  const suggest = useSuggestGym();

  if (!position) {
    return (
      <Screen title="Suggest a gym">
        <Text style={{ color: colors.text, fontSize: 16 }}>
          Open this from the map: move the map so the gym is in the middle, then tap “Missing a gym?”.
        </Text>
        <PrimaryButton label="Back" onPress={() => router.back()} />
      </Screen>
    );
  }
  if (suggest.isSuccess) {
    return (
      <Screen title="Thanks!">
        <Text style={{ color: colors.text, fontSize: 16 }}>
          A moderator will check “{name.trim()}” and add it to the map.
        </Text>
        <PrimaryButton label="Done" onPress={() => router.back()} />
      </Screen>
    );
  }

  const serverErrors = suggest.isError ? serverFieldErrors(suggest.error) : {};
  const submit = () => {
    const trimmed = name.trim();
    if (!trimmed) {
      setNameMissing(true);
      return;
    }
    suggest.mutate({
      name: trimmed,
      address: address.trim() || undefined,
      note: note.trim() || undefined,
      latitude: position.latitude,
      longitude: position.longitude,
    });
  };

  return (
    <Screen title="Suggest a gym" subtitle="The gym goes where the middle of the map was.">
      <TextField
        label="Gym name"
        value={name}
        onChangeText={(value) => {
          setName(value);
          setNameMissing(false);
        }}
        maxLength={120}
        error={nameMissing ? 'Enter the gym’s name.' : serverErrors.name}
      />
      <TextField label="Address (optional)" value={address} onChangeText={setAddress} maxLength={300} error={serverErrors.address} />
      <TextField label="Anything else? (optional)" value={note} onChangeText={setNote} multiline maxLength={500} error={serverErrors.note} />
      <FormMessage message={suggest.isError && Object.keys(serverErrors).length === 0 ? submitMessage(suggest.error) : null} />
      <PrimaryButton label="Send suggestion" onPress={submit} loading={suggest.isPending} />
    </Screen>
  );
}
