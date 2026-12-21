import AsyncStorage from '@react-native-async-storage/async-storage';
import * as Crypto from 'expo-crypto';
import { ApiError, call } from './api';
import { token } from './session';

/**
 * Learn on the phone (FR-L-01 to FR-L-09). Opened cards are kept on the phone so they can be read
 * with no network (NFR-AV-02). Progress is kept here first: someone reading without an account
 * has it only on the phone; once signed in it is sent to the API, which keeps the scores.
 * Nothing here is personal: cards, card ids and a random reading ID.
 */

export type Category =
  | 'motor' | 'fire_property' | 'marine' | 'personal_accident' | 'health' | 'life' | 'funeral' | 'agriculture' | 'micro';

export const CATEGORY_NAMES: Record<Category, string> = {
  motor: 'Motor', fire_property: 'Property', marine: 'Marine', personal_accident: 'Personal accident', health: 'Health',
  life: 'Life', funeral: 'Funeral', agriculture: 'Agriculture', micro: 'Micro-insurance',
};

export type CatalogueItem = {
  id: string; code: string; category: Category; businessClass: 'general' | 'life'; title: string; summary: string | null;
  versionId: string; versionNo: number; language: string; keyFactCards: number; checks: number; publishedAt: string; threePoints?: string[];
};

export type Point = { tone?: string; label?: string; text?: string };
export type Check = { id: string; question: string; options: string[]; correctIndex: number; explanation: string };
export type CardT = {
  id: string; position: number; type: string; eyebrow: string | null; title: string; body: string; points: Point[];
  example: string | null; clauseRef: string | null; keyFact: boolean; critical: boolean; check: Check | null;
};
/** A glossary entry for a term the cards use (FR-L-08). */
export type GlossaryEntry = {
  term: string; aliases: string[]; definition: string; alsoCalled: string | null; example: string | null; cardPosition: number | null;
};

export type Version = {
  versionId: string; productId: string; productCode: string; category: Category; businessClass: string; title: string;
  summary: string | null; language: string; versionNo: number; status: string; publishedAt: string;
  currentVersionId: string | null; hasPolicyWording: boolean; threePoints: string[]; cards: CardT[];
  glossary?: GlossaryEntry[];
};
export type Wording = { versionId: string; title: string; versionNo: number; text: string };

/** What the phone remembers about one version: cards viewed in order, the resume card, the answers kept. */
export type Local = { viewed: string[]; last: string | null; answers: Record<string, number>; dirty: boolean };

export type Scores = {
  keyFactCards: number; keyFactsRead: number; readPercent: number; checks: number; understood: number;
  resume: CardT | null; next: CardT | null; finished: boolean;
};

type ServerProgress = {
  versionId: string; viewedCardIds: string[]; resumeCardId: string | null; firstAnswers: Record<string, boolean>;
};

const K = {
  catalogue: (lang: string) => `learn.catalogue.${lang}`,
  version: (id: string) => `learn.version.${id}`,
  wording: (id: string) => `learn.wording.${id}`,
  started: (productId: string) => `learn.started.${productId}`,
  progress: (id: string) => `learn.progress.${id}`,
  readingId: 'learn.readingId',
  events: 'learn.events',
};

async function getJson<T>(key: string): Promise<T | null> {
  const raw = await AsyncStorage.getItem(key);
  return raw ? (JSON.parse(raw) as T) : null;
}

async function setJson(key: string, value: unknown): Promise<void> {
  await AsyncStorage.setItem(key, JSON.stringify(value));
}

/** Calls the API as the signed-in client when there is one, otherwise without an account. */
async function get<T>(path: string): Promise<T> {
  return call<T>('GET', path, undefined, (await token()) ?? undefined);
}

export type Loaded<T> = { data: T; offline: boolean };

/** The catalogue, or the copy saved last time when there is no network (Figma 01, 01o). */
export async function catalogue(lang: string): Promise<Loaded<CatalogueItem[]>> {
  try {
    const data = await get<CatalogueItem[]>(`/v1/products?lang=${encodeURIComponent(lang)}`);
    await setJson(K.catalogue(lang), data);
    return { data, offline: false };
  } catch (e) {
    const saved = await getJson<CatalogueItem[]>(K.catalogue(lang));
    if (e instanceof ApiError && e.code === 'offline' && saved) return { data: saved, offline: true };
    throw e;
  }
}

/** Whether a version's cards are saved on this phone. */
export async function saved(versionId: string): Promise<boolean> {
  return (await AsyncStorage.getItem(K.version(versionId))) !== null;
}

/**
 * The version a client reads for a product: the one they started, even after a newer one is
 * published (SDD 3.2.1 v), else the published one. `updated` says a newer version exists.
 */
export async function versionFor(productId: string, lang: string): Promise<Loaded<Version> & { updated: boolean }> {
  const startedId = await AsyncStorage.getItem(K.started(productId));
  let latest: Version | null = null;
  let offline = false;
  try {
    latest = await get<Version>(`/v1/products/${productId}/content?lang=${encodeURIComponent(lang)}`);
    await setJson(K.version(latest.versionId), latest);
  } catch (e) {
    if (!(e instanceof ApiError && e.code === 'offline')) throw e;
    offline = true;
  }
  if (startedId && (!latest || startedId !== latest.versionId)) {
    const started = await version(startedId).catch(() => null);
    if (started) {
      const current = latest?.versionId ?? started.data.currentVersionId;
      return { data: started.data, offline: offline || started.offline, updated: !!current && current !== startedId };
    }
  }
  if (latest) return { data: latest, offline, updated: false };
  throw new ApiError(0, 'offline', 'This product needs internet the first time you open it.');
}

/** One version by id, from the phone first: a published version never changes. */
export async function version(versionId: string): Promise<Loaded<Version>> {
  const cached = await getJson<Version>(K.version(versionId));
  if (cached) {
    // Refresh in the background whether a newer version exists; the cards stay the same
    get<Version>(`/v1/versions/${versionId}`).then((v) => setJson(K.version(versionId), v)).catch(() => undefined);
    return { data: cached, offline: false };
  }
  const data = await get<Version>(`/v1/versions/${versionId}`);
  await setJson(K.version(versionId), data);
  return { data, offline: false };
}

/** Starts (or switches to) a version: the client keeps reading it until they choose the new one. */
export async function startVersion(productId: string, versionId: string): Promise<void> {
  await AsyncStorage.setItem(K.started(productId), versionId);
}

export async function wording(versionId: string): Promise<Wording> {
  try {
    const w = await get<Wording>(`/v1/versions/${versionId}/wording`);
    await setJson(K.wording(versionId), w);
    return w;
  } catch (e) {
    const cached = await getJson<Wording>(K.wording(versionId));
    if (cached) return cached;
    throw e;
  }
}

// ---- progress ----

export async function local(versionId: string): Promise<Local> {
  return (await getJson<Local>(K.progress(versionId))) ?? { viewed: [], last: null, answers: {}, dirty: false };
}

/** Records that a card was opened; it becomes the resume point (FR-L-03). */
export async function viewCard(versionId: string, cardId: string): Promise<Local> {
  const p = await local(versionId);
  const viewed = p.viewed.includes(cardId) ? p.viewed : [...p.viewed, cardId];
  const next = { ...p, viewed, last: cardId, dirty: true };
  await setJson(K.progress(versionId), next);
  return next;
}

/** Keeps the answer to a check: the first one, or the right one once a redo gets it right (FR-L-04). */
export async function answerCheck(versionId: string, checkId: string, option: number, correctIndex: number): Promise<{ local: Local; first: boolean }> {
  const p = await local(versionId);
  if (checkId in p.answers) {
    // A redo: the answer kept is the right one once there is one, so a right answer raises Understood and a wrong one
    // afterwards takes nothing away
    if (p.answers[checkId] !== correctIndex && option === correctIndex) {
      const next = { ...p, answers: { ...p.answers, [checkId]: option }, dirty: true };
      await setJson(K.progress(versionId), next);
      return { local: next, first: false };
    }
    return { local: p, first: false };
  }
  const next = { ...p, answers: { ...p.answers, [checkId]: option }, dirty: true };
  await setJson(K.progress(versionId), next);
  return { local: next, first: true };
}

/** Read % of key-fact cards and Understood x of y, worked out on the phone (FR-L-04, SDD 3.5). */
export function scores(v: Version, p: Local): Scores {
  const keyFacts = v.cards.filter((c) => c.keyFact);
  const read = keyFacts.filter((c) => p.viewed.includes(c.id)).length;
  const withCheck = v.cards.filter((c) => c.check);
  const understood = withCheck.filter((c) => c.check!.id in p.answers && p.answers[c.check!.id] === c.check!.correctIndex).length;
  const resume = v.cards.find((c) => c.id === p.last) ?? null;
  const next = keyFacts.find((c) => !p.viewed.includes(c.id)) ?? null;
  return {
    keyFactCards: keyFacts.length,
    keyFactsRead: read,
    readPercent: keyFacts.length ? Math.floor((100 * read) / keyFacts.length) : 0,
    checks: withCheck.length,
    understood,
    resume,
    next,
    finished: keyFacts.length > 0 && read === keyFacts.length,
  };
}

/**
 * Sends progress not yet saved and takes in progress made on other phones, when signed in.
 * Answers from the API win when they are right: it already holds them.
 */
export async function sync(versionIds: string[]): Promise<void> {
  const t = await token();
  if (!t || versionIds.length === 0) return;
  for (const id of versionIds) {
    const p = await local(id);
    if (!p.dirty) continue;
    const answers = Object.entries(p.answers).map(([checkId, option]) => ({ checkId, option }));
    try {
      const server = await call<ServerProgress>('PUT', `/v1/reading/${id}`, { viewed: p.viewed, lastCardId: p.last, answers }, t);
      await merge(id, server, false);
    } catch (e) {
      if (e instanceof ApiError && e.status === 404) await setJson(K.progress(id), { ...p, dirty: false });
      if (e instanceof ApiError && e.code === 'offline') return;
    }
  }
  try {
    const list = await call<ServerProgress[]>('GET', `/v1/reading?versionIds=${versionIds.join(',')}`, undefined, t);
    for (const server of list) await merge(server.versionId, server, true);
  } catch {
    // offline or signed out meanwhile: the phone's copy is still good
  }
}

async function merge(versionId: string, server: ServerProgress, keepDirty: boolean): Promise<void> {
  const p = await local(versionId);
  const v = await getJson<Version>(K.version(versionId));
  const viewed = [...new Set([...server.viewedCardIds, ...p.viewed])];
  const answers = { ...p.answers };
  for (const [checkId, correct] of Object.entries(server.firstAnswers)) {
    const check = v?.cards.find((c) => c.check?.id === checkId)?.check;
    if (!check) continue;
    // The API keeps right or wrong; stand in an answer with the same result. A right answer on the server always wins,
    // and a wrong one never replaces an answer the phone already has (it may be a right redo not sent yet).
    if (correct) answers[checkId] = check.correctIndex;
    else if (!(checkId in answers)) answers[checkId] = (check.correctIndex + 1) % check.options.length;
  }
  await setJson(K.progress(versionId), {
    viewed, last: p.last ?? server.resumeCardId, answers, dirty: keepDirty ? p.dirty : false,
  } satisfies Local);
}

// ---- anonymous reading analytics (FR-L-09) ----

type ReadingEvent = { cardId: string; seconds: number; checkCorrect?: boolean };

/** A random ID kept only for reading analytics, never the login device ID or the account. */
async function readingId(): Promise<string> {
  let id = await AsyncStorage.getItem(K.readingId);
  if (!id) {
    id = Crypto.randomUUID();
    await AsyncStorage.setItem(K.readingId, id);
  }
  return id;
}

export async function recordTime(cardId: string, seconds: number, checkCorrect?: boolean): Promise<void> {
  const queue = (await getJson<ReadingEvent[]>(K.events)) ?? [];
  queue.push({ cardId, seconds: Math.max(0, Math.round(seconds)), ...(checkCorrect === undefined ? {} : { checkCorrect }) });
  await setJson(K.events, queue.slice(-500));
}

/**
 * Sends the queued reading times. A signed-in client who left reading analytics off sends
 * nothing and the queue is dropped (FR-A-04: off by default).
 */
export async function flushEvents(analyticsAllowed: boolean | null): Promise<void> {
  const queue = (await getJson<ReadingEvent[]>(K.events)) ?? [];
  if (queue.length === 0) return;
  if (analyticsAllowed === false) {
    await AsyncStorage.removeItem(K.events);
    return;
  }
  const t = analyticsAllowed === null ? undefined : (await token()) ?? undefined;
  const deviceId = await readingId();
  try {
    for (let i = 0; i < queue.length; i += 100) {
      await call('POST', '/v1/reading/events', { deviceId, events: queue.slice(i, i + 100) }, t);
    }
    await AsyncStorage.removeItem(K.events);
  } catch {
    // try again next time
  }
}

/** About 20 seconds a card (FR-L-12's "about N min left"). */
export function minutesLeft(s: Scores): number {
  return Math.max(1, Math.ceil(((s.keyFactCards - s.keyFactsRead) * 20) / 60));
}

/** Forgets reading progress on this phone, e.g. when someone logs out or forgets the account. */
export async function clearProgress(): Promise<void> {
  const keys = (await AsyncStorage.getAllKeys()).filter((k) => k.startsWith('learn.progress.'));
  await AsyncStorage.multiRemove(keys);
}

/** The reading language: the client's own once signed in, else the one chosen on the welcome screen. */
export async function language(): Promise<string> {
  return (await AsyncStorage.getItem('app.language')) ?? 'en';
}

/** Whether the welcome screen's language choice was made on this phone. */
export async function languageChosen(): Promise<boolean> {
  return (await AsyncStorage.getItem('app.language')) !== null;
}

export async function setLanguage(lang: string): Promise<void> {
  await AsyncStorage.setItem('app.language', lang);
}
