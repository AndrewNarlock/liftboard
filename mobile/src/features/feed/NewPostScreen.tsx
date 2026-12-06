import { router } from 'expo-router';
import { useState } from 'react';

import { FormMessage } from '@/components/FormMessage';
import { PrimaryButton } from '@/components/PrimaryButton';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { serverFieldErrors, submitMessage } from '@/lib/forms';

import { GymChooser, useGymChoice } from '../gyms/GymChooser';
import { useMyProfile } from '../profile/useMyProfile';

import { AudienceChoice, type PostAudience } from './AudienceChoice';
import { useCreatePost } from './useFeed';

/** The longest post the server accepts. */
export const MAX_POST = 1000;

/** Props for {@link NewPostScreen}. */
export interface NewPostScreenProps {
  /** A gym the post is about, when opened from a gym's screen. */
  readonly gymId?: string;
  /** Text to start with, such as a badge to share; the user can edit it. */
  readonly initialText?: string;
}

/**
 * Writes a text post for everyone or for followers only; posts have no photos (docs/PLAN.md
 * section 16). A post for everyone shows on Nearby around a gym: the gym from the route, else the
 * nearest one, and the user can change it. A followers-only post keeps the route's gym, if any.
 */
export function NewPostScreen({ gymId, initialText }: NewPostScreenProps) {
  const profile = useMyProfile();
  const unit = profile.data?.unitPreference ?? 'KG';
  const privateProfile = profile.data?.profileVisibility === 'FOLLOWERS';
  const gymChoice = useGymChoice(gymId);
  const create = useCreatePost();
  const [text, setText] = useState(initialText ?? '');
  const [picked, setPicked] = useState<PostAudience>('PUBLIC');
  const [gymError, setGymError] = useState<string | undefined>(undefined);

  const audience: PostAudience = privateProfile ? 'FOLLOWERS' : picked;
  const forEveryone = audience === 'PUBLIC';
  const trimmed = text.trim();
  const tooLong = trimmed.length > MAX_POST;
  const serverErrors = create.isError ? serverFieldErrors(create.error) : {};

  const submit = () => {
    const postGym = forEveryone ? gymChoice.gym?.id : gymId;
    if (forEveryone && !postGym) {
      setGymError('Choose a gym, so lifters nearby can see it.');
      return;
    }
    create.mutate({ body: trimmed, gymId: postGym, audience }, { onSuccess: () => router.back() });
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
      <AudienceChoice value={audience} onChange={setPicked} privateProfile={privateProfile} />
      {forEveryone ? (
        <GymChooser choice={gymChoice} unit={unit} label="Shows on Nearby around" error={gymError} onChosen={() => setGymError(undefined)} />
      ) : null}
      <FormMessage message={fieldProblem ?? (create.isError ? submitMessage(create.error) : null)} />
      <PrimaryButton
        label="Post"
        onPress={submit}
        disabled={trimmed.length === 0 || tooLong}
        loading={create.isPending}
      />
    </Screen>
  );
}
