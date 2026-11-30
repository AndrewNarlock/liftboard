import { ImageManipulator, SaveFormat } from 'expo-image-manipulator';
import * as ImagePicker from 'expo-image-picker';

import { absoluteUrl } from '@/api/client';
import { ApiFailure } from '@/api/errors';

import { createUpload } from '../profile/profileApi';

/** Longest side of the photo sent to the server, which re-encodes it to at most 1600 px anyway. */
export const PHOTO_UPLOAD_SIZE = 2000;

/** Why picking a photo produced nothing, other than an error. */
export type PhotoPickOutcome = 'cancelled' | 'permissionDenied';

/**
 * Lets the user pick a photo for a post, shrinks it on the phone and returns a JPEG. Re-encoding
 * here bakes in the rotation and turns HEIC photos into JPEG; the server re-encodes it again and
 * strips all metadata, including the location (docs/adr/0007).
 *
 * @returns the local URI of the prepared JPEG, or why there is none
 */
export async function pickPostPhoto(): Promise<string | PhotoPickOutcome> {
  const permission = await ImagePicker.requestMediaLibraryPermissionsAsync();
  if (!permission.granted) {
    return 'permissionDenied';
  }
  const picked = await ImagePicker.launchImageLibraryAsync({ mediaTypes: ['images'], quality: 1 });
  const asset = picked.canceled ? undefined : picked.assets[0];
  if (!asset) {
    return 'cancelled';
  }
  const context = ImageManipulator.manipulate(asset.uri);
  if (Math.max(asset.width, asset.height) > PHOTO_UPLOAD_SIZE) {
    context.resize(asset.width >= asset.height ? { width: PHOTO_UPLOAD_SIZE, height: null } : { width: null, height: PHOTO_UPLOAD_SIZE });
  }
  const rendered = await context.renderAsync();
  const saved = await rendered.saveAsync({ format: SaveFormat.JPEG, compress: 0.85 });
  return saved.uri;
}

/**
 * Uploads a prepared JPEG straight to storage through a pre-signed URL.
 *
 * @param fileUri a local JPEG, from {@link pickPostPhoto}
 * @returns the upload id to send with the post
 * @throws ApiFailure if any step fails
 */
export async function uploadPostPhoto(fileUri: string): Promise<string> {
  const blob = await (await fetch(fileUri)).blob();
  const ticket = await createUpload({ purpose: 'POST_PHOTO', contentType: 'image/jpeg', sizeBytes: blob.size });
  let response: Response;
  try {
    response = await fetch(absoluteUrl(ticket.url), { method: ticket.method, headers: ticket.headers, body: blob });
  } catch {
    throw new ApiFailure('network', 'Could not upload the photo.');
  }
  if (!response.ok) {
    throw new ApiFailure('api', 'The photo could not be uploaded. Please try again.', { status: response.status });
  }
  return ticket.uploadId;
}
