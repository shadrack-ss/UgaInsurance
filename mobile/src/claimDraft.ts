import AsyncStorage from '@react-native-async-storage/async-storage';
import { xchacha20poly1305 } from '@noble/ciphers/chacha.js';
import { getRandomBytes } from 'expo-crypto';
import { ApiError } from './api';
import { Claim, claims } from './claims';
import { getItem, setItem } from './storage';

/**
 * The claim draft kept on the phone (FR-C-03, NFR-R-02, NFR-AV-02). A person reporting a claim may be
 * in a village with no signal, and what they typed must survive the app closing and a week offline.
 *
 * What is kept is encrypted, because it can describe an illness or a death: the text is sealed with
 * XChaCha20-Poly1305 under a random 32-byte key that lives in the phone's secure storage, and only the
 * sealed text goes into ordinary storage. Taking a copy of the storage therefore gives nothing readable.
 * XChaCha20 is used because its 24-byte nonce can be drawn at random for every save without ever
 * repeating, so there is no counter to keep (and lose) between app starts.
 *
 * There is one draft at a time. It is never deleted by the clock: the claim deadline is what matters,
 * and a draft that vanished on day 8 would lose the one record the client has. It is removed only when
 * the claim has been sent, or when the person discards it.
 */
export type Draft = {
  /** Made once and reused for every retry, so a claim sent twice is still one claim (FR-C-03). */
  draftId: string;
  policyId: string;
  type: string | null;
  /** Written YYYY-MM-DD, or null while the person has not chosen. */
  date: string | null;
  description: string;
  amount: string;
  /** The person tapped Send but there was no connection; it goes by itself when one returns. */
  waiting: boolean;
  savedAt: string;
};

const KEY_NAME = 'claim_draft_key';
const DRAFT_NAME = 'claim_draft';

const hex = (b: Uint8Array) => Array.from(b, (x) => x.toString(16).padStart(2, '0')).join('');
const unhex = (s: string) => Uint8Array.from(s.match(/../g) ?? [], (h) => parseInt(h, 16));

async function key(): Promise<Uint8Array> {
  const have = await getItem(KEY_NAME);
  if (have) return unhex(have);
  const fresh = getRandomBytes(32);
  await setItem(KEY_NAME, hex(fresh));
  return fresh;
}

/** nonce (24 bytes) followed by the sealed text, written in hex. */
export async function seal(text: string): Promise<string> {
  const nonce = getRandomBytes(24);
  const sealed = xchacha20poly1305(await key(), nonce).encrypt(new TextEncoder().encode(text));
  return hex(nonce) + hex(sealed);
}

/** Opens what {@link seal} made; a changed or foreign value throws, never returns wrong text. */
export async function open(stored: string): Promise<string> {
  const bytes = unhex(stored);
  const plain = xchacha20poly1305(await key(), bytes.slice(0, 24)).decrypt(bytes.slice(24));
  return new TextDecoder().decode(plain);
}

export async function saveDraft(d: Draft): Promise<void> {
  await AsyncStorage.setItem(DRAFT_NAME, await seal(JSON.stringify({ ...d, savedAt: new Date().toISOString() })));
}

export async function loadDraft(): Promise<Draft | null> {
  const stored = await AsyncStorage.getItem(DRAFT_NAME);
  if (!stored) return null;
  try {
    return JSON.parse(await open(stored)) as Draft;
  } catch {
    // Unreadable (the key was lost, say). Better to start clean than to show a broken draft.
    await AsyncStorage.removeItem(DRAFT_NAME);
    return null;
  }
}

export async function clearDraft(): Promise<void> {
  await AsyncStorage.removeItem(DRAFT_NAME);
}

/** "2026-12-14" at midday, so the time zone cannot move it to another day; today keeps the time. */
function incidentAt(date: string): string {
  const today = new Date();
  const iso = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`;
  return date === iso ? today.toISOString() : new Date(`${date}T12:00:00`).toISOString();
}

/** Sends the claim in a draft. Throws the {@link ApiError} (code 'offline' when there is no connection). */
export async function sendDraft(d: Draft): Promise<Claim> {
  return claims.report(d.draftId, {
    policyId: d.policyId, type: d.type!, incidentAt: incidentAt(d.date!), description: d.description.trim(),
    amountClaimedUgx: d.amount.trim() ? Number(d.amount.replace(/\D/g, '')) : undefined,
  });
}

/**
 * Sends a waiting draft, if there is one. Returns the claim when it went, or null when nothing was waiting
 * or the connection is still down (the draft stays). Any other refusal is thrown so the person sees why.
 */
export async function syncWaiting(): Promise<Claim | null> {
  const d = await loadDraft();
  if (!d?.waiting) return null;
  try {
    const claim = await sendDraft(d);
    await clearDraft();
    return claim;
  } catch (e) {
    if (e instanceof ApiError && e.code === 'offline') return null;
    throw e;
  }
}
