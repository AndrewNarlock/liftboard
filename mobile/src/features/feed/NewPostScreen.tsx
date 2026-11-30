import { router } from 'expo-router';
import { useState } from 'react';
import { Image, StyleSheet, Text, View } from 'react-native';

import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { serverFieldErrors, submitMessage } from '@/lib/forms';
import { useTheme } from '@/theme';

import { GymChooser, useGymChoice } from '../gyms/GymChooser';
import { useMyProfile } from '../profile/useMyProfile';

import { AudienceChoice, type PostAudience } from './AudienceChoice';
import { pickPostPhoto, uploadPostPhoto } from './postPhoto';
import { useCreatePost } from './useFeed';

/** The longest post the server accepts. */
export const MAX_POST = 1000;

/** Props for {@link NewPostScreen}. */
export interface NewPostScreenProps {
  /** A gym the post is about, when opened from a gym's screen. */
  readonly gymId?: string;
}

/**
 * Writes a text post, with an optional photo, for everyone or for followers only. A post for
 * everyone shows on Nearby around a gym: the gym from the route, else the nearest one, and the
 * user can change it. A followers-only post keeps the route's gym, if any.
 */
export function NewPostScreen({ gymId }: NewPostScreenProps) {
  const { colors, spacing, radius } = useTheme();
  const profile = useMyProfile();
  const unit = profile.data?.unitPreference ?? 'KG';
  const privateProfile = profile.data?.profileVisibility === 'FOLLOWERS';
  const gymChoice = useGymChoice(gymId);
  const create = useCreatePost();
  const [text, setText] = useState('');
  const [photo, setPhoto] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);
  const [uploadError, setUploadError] = useState<string | null>(null);
  const [picked, setPicked] = useState<PostAudience>('PUBLIC');
  const [gymError, setGymError] = useState<string | undefined>(undefined);

  const audience: PostAudience = privateProfile ? 'FOLLOWERS' : picked;
  const forEveryone = audience === 'PUBLIC';
  const trimmed = text.trim();
  const tooLong = trimmed.length > MAX_POST;
  const serverErrors = create.isError ? serverFieldErrors(create.error) : {};

  const choosePhoto = async () => {
    setNotice(null);
    const result = await pickPostPhoto();
    if (result === 'permissionDenied') {
      setNotice('Allow photo access in Settings to add a photo.');
    } else if (result !== 'cancelled') {
      setPhoto(result);
    }
  };

  const submit = async () => {
    setUploadError(null);
    const postGym = forEveryone ? gymChoice.gym?.id : gymId;
    if (forEveryone && !postGym) {
      setGymError('Choose a gym, so lifters nearby can see it.');
      return;
    }
    let photoUploadId: string | undefined;
    if (photo) {
      setUploading(true);
      try {
        photoUploadId = await uploadPostPhoto(photo);
      } catch (error) {
        setUploadError(submitMessage(error));
        return;
      } finally {
        setUploading(false);
      }
    }
    create.mutate(
      { body: trimmed.length > 0 ? trimmed : undefined, photoUploadId, gymId: postGym, audience },
      { onSuccess: () => router.back() },
    );
  };

  const fieldProblem = serverErrors.audience ?? serverErrors.gymId;
  return (
    <Screen title="New post">
      <TextField
        label="What happened?"
        value={text}
        onChangeText={setText}
        multiline
        maxLength={MAX_POST + 100}
        error={tooLong ? `At most ${MAX_POST} characters` : undefined}
      />
      {photo ? (
        <View style={{ gap: spacing.sm }}>
          <Image accessibilityLabel="Chosen photo" source={{ uri: photo }} style={[styles.photo, { borderRadius: radius.sm }]} />
          <PrimaryButton label="Remove photo" variant="secondary" onPress={() => setPhoto(null)} />
        </View>
      ) : (
        <PrimaryButton label="Add a photo" variant="secondary" onPress={() => void choosePhoto()} />
      )}
      <AudienceChoice value={audience} onChange={setPicked} privateProfile={privateProfile} />
      {forEveryone ? (
        <GymChooser choice={gymChoice} unit={unit} label="Shows on Nearby around" error={gymError} onChosen={() => setGymError(undefined)} />
      ) : null}
      <FormMessage tone="info" message={notice} />
      <FormMessage message={uploadError ?? fieldProblem ?? (create.isError ? submitMessage(create.error) : null)} />
      <PrimaryButton
        label="Post"
        onPress={() => void submit()}
        disabled={(trimmed.length === 0 && !photo) || tooLong}
        loading={uploading || create.isPending}
      />
      <Text style={{ color: colors.textMuted, fontSize: 13 }}>Photos are re-saved without location data.</Text>
    </Screen>
  );
}

const styles = StyleSheet.create({
  photo: { width: '100%', aspectRatio: 4 / 3 },
});
