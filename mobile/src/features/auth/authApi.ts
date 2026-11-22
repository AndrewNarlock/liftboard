import { callApi, callApiNoContent } from '@/api/call';
import { api, type ApiClient } from '@/api/client';
import type {
  LoginRequest,
  PasswordResetConfirmRequest,
  Session,
  SignupRequest,
  SocialSignInRequest,
  SocialSignInResult,
  VerifySignupRequest,
} from '@/api/schema';

/**
 * Calls to the sign-in endpoints. Every function throws `ApiFailure` on failure. Tests pass their
 * own client.
 */

/** Starts a signup; the server emails a 6-digit code. */
export function startSignup(body: SignupRequest, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.POST('/api/v1/auth/signup', { body }));
}

/** Finishes a signup with the emailed code and returns the new session. */
export function verifySignup(body: VerifySignupRequest, client: ApiClient = api): Promise<Session> {
  return callApi(client.POST('/api/v1/auth/signup/verify', { body }));
}

/** Sends a new signup code. */
export function resendSignupCode(email: string, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.POST('/api/v1/auth/signup/resend', { body: { email } }));
}

/** Signs in with email and password. */
export function login(body: LoginRequest, client: ApiClient = api): Promise<Session> {
  return callApi(client.POST('/api/v1/auth/login', { body }));
}

/** Signs in or signs up with Apple or Google. */
export function socialSignIn(body: SocialSignInRequest, client: ApiClient = api): Promise<SocialSignInResult> {
  return callApi(client.POST('/api/v1/auth/social', { body }));
}

/** Exchanges a refresh token for a new pair. */
export function refreshSession(refreshToken: string, client: ApiClient = api): Promise<Session> {
  return callApi(client.POST('/api/v1/auth/refresh', { body: { refreshToken } }));
}

/** Ends the session a refresh token belongs to. */
export function logout(refreshToken: string, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.POST('/api/v1/auth/logout', { body: { refreshToken } }));
}

/** Ends every session of the signed-in user. */
export function logoutEverywhere(client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.POST('/api/v1/auth/logout-all'));
}

/** Emails a password reset code. */
export function requestPasswordReset(email: string, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.POST('/api/v1/auth/password-reset', { body: { email } }));
}

/** Sets a new password with the emailed code. */
export function confirmPasswordReset(body: PasswordResetConfirmRequest, client: ApiClient = api): Promise<void> {
  return callApiNoContent(client.POST('/api/v1/auth/password-reset/confirm', { body }));
}

/** Checks whether a username is free. */
export async function checkUsername(
  username: string,
  client: ApiClient = api,
): Promise<{ available: boolean; reason?: string }> {
  return callApi(client.GET('/api/v1/auth/username-availability', { params: { query: { username } } }));
}
