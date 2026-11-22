import * as SecureStore from 'expo-secure-store';

/**
 * Small wrapper around the iOS Keychain and Android Keystore (`expo-secure-store`).
 *
 * Tokens are stored here and nowhere else: never in AsyncStorage, never in logs
 * (docs/security.md). Items are readable after the first unlock following a restart, so a
 * background refresh still works, and they never leave this device in a backup.
 */
const OPTIONS: SecureStore.SecureStoreOptions = {
  keychainAccessible: SecureStore.AFTER_FIRST_UNLOCK,
};

/**
 * Reads a stored value.
 *
 * @param key letters, digits, `.`, `-` and `_` only
 * @returns the value, or `null` if nothing is stored or the store cannot be read
 */
export async function readSecure(key: string): Promise<string | null> {
  try {
    return await SecureStore.getItemAsync(key, OPTIONS);
  } catch {
    // A corrupted or locked keychain entry must not crash the app; the user signs in again.
    return null;
  }
}

/**
 * Stores a value, replacing any previous one.
 *
 * @param key letters, digits, `.`, `-` and `_` only
 * @param value keep it small: iOS has rejected values above about 2 KB
 */
export async function writeSecure(key: string, value: string): Promise<void> {
  await SecureStore.setItemAsync(key, value, OPTIONS);
}

/**
 * Deletes a stored value. Deleting a missing value is not an error.
 *
 * @param key the key
 */
export async function deleteSecure(key: string): Promise<void> {
  try {
    await SecureStore.deleteItemAsync(key, OPTIONS);
  } catch {
    // Nothing to clean up.
  }
}
