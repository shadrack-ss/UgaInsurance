import * as Crypto from 'expo-crypto';
import { Platform } from 'react-native';
import { api, ApiError, Session } from './api';
import { getItem, getProtected, removeItem, setItem, setProtected } from './storage';

/**
 * Who is signed in on this phone. The access token is kept in memory only; the refresh token,
 * the device ID and the name and number shown on the log-in screen are kept in secure storage.
 */
const KEYS = {
  device: 'ugi.device',
  refresh: 'ugi.refresh',
  profile: 'ugi.profile',
  fingerprintPin: 'ugi.fingerprint-pin',
  fingerprintOn: 'ugi.fingerprint-on',
};

export type SavedProfile = { phone: string; maskedPhone: string; firstName: string; surname: string };

let accessToken: string | null = null;
let accessExpires = 0;
/**
 * The app opens only with the PIN or fingerprint and locks after 5 minutes idle (NFR-S-01).
 * Until the client unlocks it in this run of the app, no token is handed out, even though a
 * refresh token is saved.
 */
let unlocked = false;
let lastActive = Date.now();
export const IDLE_LIMIT_MS = 5 * 60 * 1000;

export const platform = Platform.OS;

export async function deviceId(): Promise<string> {
  let id = await getItem(KEYS.device);
  if (!id) {
    id = Crypto.randomUUID();
    await setItem(KEYS.device, id);
  }
  return id;
}

export async function savedProfile(): Promise<SavedProfile | null> {
  const raw = await getItem(KEYS.profile);
  return raw ? (JSON.parse(raw) as SavedProfile) : null;
}

/** Called after any successful sign-up, log-in or PIN reset. */
export async function start(session: Session, phone: string): Promise<void> {
  // A PIN log-in replaces the saved session: end the old one at the server
  const previous = await getItem(KEYS.refresh);
  if (previous && previous !== session.refreshToken) void api.logOut(previous).catch(() => undefined);
  unlocked = true;
  lastActive = Date.now();
  accessToken = session.accessToken;
  accessExpires = Date.now() + (session.expiresIn - 30) * 1000;
  await setItem(KEYS.refresh, session.refreshToken);
  await setItem(KEYS.profile, JSON.stringify({
    phone, maskedPhone: session.client.phone, firstName: session.client.firstName, surname: session.client.surname,
  } satisfies SavedProfile));
}

/** A valid access token, renewing it with the refresh token when needed; null = log in again. */
export async function token(): Promise<string | null> {
  if (!unlocked) return null;
  if (accessToken && Date.now() < accessExpires) return accessToken;
  const refresh = await getItem(KEYS.refresh);
  if (!refresh) return null;
  try {
    const profile = await savedProfile();
    const next = await api.refresh(refresh, await deviceId());
    await start(next, profile?.phone ?? '');
    return next.accessToken;
  } catch (e) {
    if (e instanceof ApiError && e.status === 401) await removeItem(KEYS.refresh);
    return null;
  }
}

/** Locks the app: the PIN or fingerprint is needed again. The session itself stays. */
export function lock(): void {
  unlocked = false;
  accessToken = null;
}

export function isUnlocked(): boolean {
  return unlocked;
}

/** Any touch counts as activity. */
export function touch(): void {
  lastActive = Date.now();
}

export function idleTooLong(now = Date.now()): boolean {
  return now - lastActive > IDLE_LIMIT_MS;
}

/** Ends the session here. The profile stays so the log-in screen can greet the client. */
export async function logOut(): Promise<void> {
  const refresh = await getItem(KEYS.refresh);
  accessToken = null;
  unlocked = false;
  await removeItem(KEYS.refresh);
  if (refresh) await api.logOut(refresh).catch(() => undefined);
}

/** "Not you?" on the log-in screen: forget this phone's client entirely. */
export async function forget(): Promise<void> {
  await logOut();
  await removeItem(KEYS.profile);
  await disableFingerprint();
}

export async function fingerprintEnabled(): Promise<boolean> {
  return Platform.OS !== 'web' && (await getItem(KEYS.fingerprintOn)) === 'yes';
}

/** The PIN is kept behind the fingerprint so the phone can log in with it (FR-A-03). */
export async function enableFingerprint(pin: string): Promise<void> {
  await setProtected(KEYS.fingerprintPin, pin);
  await setItem(KEYS.fingerprintOn, 'yes');
}

export async function disableFingerprint(): Promise<void> {
  if (Platform.OS === 'web') return;
  await removeItem(KEYS.fingerprintPin).catch(() => undefined);
  await removeItem(KEYS.fingerprintOn);
}

/** Asks for the fingerprint and returns the PIN it protects; null if cancelled or unavailable. */
export async function pinFromFingerprint(): Promise<string | null> {
  try {
    return await getProtected(KEYS.fingerprintPin);
  } catch {
    return null;
  }
}
