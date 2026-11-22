import * as AppleAuthentication from 'expo-apple-authentication';
import * as Crypto from 'expo-crypto';
import { Platform } from 'react-native';

/** What the server needs to verify an Apple sign-in. */
export interface AppleCredential {
  /** The identity token (a JWT signed by Apple). */
  readonly idToken: string;
  /** The random value made for this sign-in. Apple received only its SHA-256. */
  readonly nonce: string;
}

/**
 * Returns whether Sign in with Apple can be offered on this device (iOS 13+ only).
 */
export async function isAppleSignInAvailable(): Promise<boolean> {
  if (Platform.OS !== 'ios') {
    return false;
  }
  try {
    return await AppleAuthentication.isAvailableAsync();
  } catch {
    return false;
  }
}

/**
 * Shows Apple's sign-in sheet.
 *
 * A fresh random nonce is made for every attempt. Apple puts its SHA-256 inside the identity token,
 * and the server checks that it matches the raw value we send, so a captured token cannot be
 * replayed by someone else.
 *
 * @returns the credential, or `null` if the user cancelled
 * @throws if Apple returns no identity token or sign-in fails for another reason
 */
export async function signInWithApple(): Promise<AppleCredential | null> {
  const nonce = Crypto.randomUUID();
  const hashedNonce = await Crypto.digestStringAsync(Crypto.CryptoDigestAlgorithm.SHA256, nonce);
  try {
    const credential = await AppleAuthentication.signInAsync({
      requestedScopes: [AppleAuthentication.AppleAuthenticationScope.EMAIL],
      nonce: hashedNonce,
    });
    if (!credential.identityToken) {
      throw new Error('Apple did not return an identity token.');
    }
    return { idToken: credential.identityToken, nonce };
  } catch (error) {
    if (typeof error === 'object' && error !== null && (error as { code?: string }).code === 'ERR_REQUEST_CANCELED') {
      return null;
    }
    throw error;
  }
}
