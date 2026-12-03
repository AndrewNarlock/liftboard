import { callApi, callApiNoContent } from '@/api/call';
import { api, type ApiClient } from '@/api/client';
import type {
  BodyWeight,
  MyProfile,
  PublicProfile,
  UpdateProfileRequest,
} from '@/api/schema';

/** Calls to the profile endpoints. Every function throws `ApiFailure` on failure. */

/** The signed-in user's own profile. */
export function getMyProfile(client: ApiClient = api): Promise<MyProfile> {
  return callApi(client.GET('/api/v1/users/me'));
}

/** Changes profile fields or settings; only the fields given change. */
export function updateMyProfile(body: UpdateProfileRequest, client: ApiClient = api): Promise<MyProfile> {
  return callApi(client.PATCH('/api/v1/users/me', { body }));
}

/** Records a body-weight measurement in kilograms. */
export function recordBodyWeight(weightKg: number, client: ApiClient = api): Promise<BodyWeight> {
  return callApi(client.POST('/api/v1/users/me/body-weight', { body: { weightKg } }));
}

/** Another user's profile, as the signed-in user may see it. */
export function getProfile(username: string, client: ApiClient = api): Promise<PublicProfile> {
  return callApi(client.GET('/api/v1/users/{username}', { params: { path: { username } } }));
}

/** Removes the avatar. */
export function removeAvatar(client: ApiClient = api): Promise<MyProfile> {
  return callApi(client.DELETE('/api/v1/users/me/avatar'));
}

/** Everything stored about the signed-in user (the DataExport schema). Only written to a file, never read field by field. */
export function exportMyData(client: ApiClient = api) {
  return callApi(client.GET('/api/v1/users/me/export'));
}

/** Deletes the signed-in user's account. Cannot be undone. */
export function deleteMyAccount(client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.DELETE('/api/v1/users/me'));
}
