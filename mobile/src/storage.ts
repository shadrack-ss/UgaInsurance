import * as SecureStore from 'expo-secure-store';
import { Platform } from 'react-native';

/**
 * Tokens live in the phone's secure storage (SDD 5.2.1 iii). The browser build used for demos has
 * none, so it falls back to localStorage — fine for made-up demo data, never for real clients.
 */
const web = Platform.OS === 'web';

export async function getItem(key: string): Promise<string | null> {
  if (web) return globalThis.localStorage?.getItem(key) ?? null;
  return SecureStore.getItemAsync(key);
}

export async function setItem(key: string, value: string): Promise<void> {
  if (web) {
    globalThis.localStorage?.setItem(key, value);
    return;
  }
  await SecureStore.setItemAsync(key, value);
}

export async function removeItem(key: string): Promise<void> {
  if (web) {
    globalThis.localStorage?.removeItem(key);
    return;
  }
  await SecureStore.deleteItemAsync(key);
}

/** A value only a fingerprint (or the phone's own lock) can read back. Native only. */
export async function setProtected(key: string, value: string): Promise<void> {
  await SecureStore.setItemAsync(key, value, { requireAuthentication: true, authenticationPrompt: 'Unlock UgaInsurance' });
}

export async function getProtected(key: string): Promise<string | null> {
  return SecureStore.getItemAsync(key, { requireAuthentication: true, authenticationPrompt: 'Unlock UgaInsurance' });
}
