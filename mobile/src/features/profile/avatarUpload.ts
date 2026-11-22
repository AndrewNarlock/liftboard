import { ImageManipulator, SaveFormat } from 'expo-image-manipulator';
import * as ImagePicker from 'expo-image-picker';

import { absoluteUrl } from '@/api/client';
import { ApiFailure } from '@/api/errors';
import type { MyProfile } from '@/api/schema';

import { createUpload, setAvatar } from './profileApi';

/** Longest side of the photo sent to the server, which re-encodes it to 512 px anyway. */
export const UPLOAD_SIZE = 1024;

/** Why picking a photo did not produce an avatar, other than an error. */
export type PickOutcome = 'cancelled' | 'permissionDenied';

/**
 * Lets the user pick a photo, crops it square on the device, shrinks it, and returns a JPEG.
 *
 * Re-encoding here also bakes in the photo's rotation and turns HEIC photos from iPhones into
 * JPEG, which is one of the two formats the server accepts. The server re-encodes it again and
 * strips all metadata (docs/adr/0007).
 *
 * @returns the local URI of the prepared JPEG, or why there is none
 */
export async function pickAvatarPhoto(): Promise<string | PickOutcome> {
  const permission = await ImagePicker.requestMediaLibraryPermissionsAsync();
  if (!permission.granted) {
    return 'permissionDenied';
  }
  const picked = await ImagePicker.launchImageLibraryAsync({
    mediaTypes: ['images'],
    allowsEditing: true,
    aspect: [1, 1],
    quality: 1,
  });
  const asset = picked.canceled ? undefined : picked.assets[0];
  if (!asset) {
    return 'cancelled';
  }
  const context = ImageManipulator.manipulate(asset.uri);
  context.resize(asset.width >= asset.height ? { width: UPLOAD_SIZE, height: null } : { width: null, height: UPLOAD_SIZE });
  const rendered = await context.renderAsync();
  const saved = await rendered.saveAsync({ format: SaveFormat.JPEG, compress: 0.85 });
  return saved.uri;
}

/**
 * Uploads a prepared JPEG straight to storage through a pre-signed URL, then asks the server to
 * use it as the avatar.
 *
 * @param fileUri a local JPEG, from {@link pickAvatarPhoto}
 * @returns the updated profile
 * @throws ApiFailure if any step fails
 */
export async function uploadAvatar(fileUri: string): Promise<MyProfile> {
  const blob = await (await fetch(fileUri)).blob();
  const ticket = await createUpload({ purpose: 'AVATAR', contentType: 'image/jpeg', sizeBytes: blob.size });
  let response: Response;
  try {
    response = await fetch(absoluteUrl(ticket.url), { method: ticket.method, headers: ticket.headers, body: blob });
  } catch {
    throw new ApiFailure('network', 'Could not upload the photo.');
  }
  if (!response.ok) {
    throw new ApiFailure('api', 'The photo could not be uploaded. Please try again.', { status: response.status });
  }
  return setAvatar(ticket.uploadId);
}
