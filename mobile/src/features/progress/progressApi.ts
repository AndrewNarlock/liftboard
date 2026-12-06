import { callApiAs, callApiNoContent } from '@/api/call';
import { api, type ApiClient } from '@/api/client';
import type { AchievementsPage, MyProgress } from '@/api/schema';

/** Calls to the levels and achievements endpoints. Every function throws `ApiFailure` on failure. */

/** The signed-in user's level, and new badges and level-ups to celebrate. */
export function getMyProgress(client: ApiClient = api): Promise<MyProgress> {
  return callApiAs<MyProgress>(client.GET('/api/v1/users/me/progress'));
}

/** Marks every new badge and level-up as shown, so each is celebrated once. */
export function markProgressSeen(client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.POST('/api/v1/users/me/progress/seen'));
}

/**
 * Sends the phone's time zone, which decides local days and weeks for XP limits and streaks.
 *
 * @param timeZone an IANA zone, such as `America/Chicago`
 */
export function setTimeZone(timeZone: string, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.PUT('/api/v1/users/me/time-zone', { body: { timeZone } }));
}

/**
 * Someone's level, showcase and badges. On your own page every badge is listed with progress.
 *
 * @param username whose page
 */
export function getAchievements(username: string, client: ApiClient = api): Promise<AchievementsPage> {
  return callApiAs<AchievementsPage>(
    client.GET('/api/v1/users/{username}/achievements', { params: { path: { username } } }),
  );
}

/**
 * Picks the badges shown under your name.
 *
 * @param keys up to 3 earned achievement keys, in order
 * @returns your page afterwards
 */
export function setShowcase(keys: readonly string[], client: ApiClient = api): Promise<AchievementsPage> {
  return callApiAs<AchievementsPage>(client.PUT('/api/v1/users/me/showcase', { body: { keys: [...keys] } }));
}
