import { callApiAs, callApiNoContent } from '@/api/call';
import { api, type ApiClient } from '@/api/client';
import type { Lift, LiftPage, LogLiftRequest } from '@/api/schema';

/** Calls to the lift endpoints. Every function throws `ApiFailure` on failure. */

/** Logs a lift for the signed-in user. It goes on the gym's Unverified board straight away. */
export function logLift(body: LogLiftRequest, client: ApiClient = api): Promise<Lift> {
  return callApiAs<Lift>(client.POST('/api/v1/lifts', { body }));
}

/** Deletes one of the signed-in user's lifts. */
export function deleteLift(id: string, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.DELETE('/api/v1/lifts/{id}', { params: { path: { id } } }));
}

/**
 * One page of a user's lift history, newest first.
 *
 * @param username whose lifts
 * @param cursor the previous page's `nextCursor`
 */
export function getUserLifts(username: string, cursor?: string, client: ApiClient = api): Promise<LiftPage> {
  return callApiAs<LiftPage>(
    client.GET('/api/v1/users/{username}/lifts', { params: { path: { username }, query: cursor ? { cursor } : {} } }),
  );
}
