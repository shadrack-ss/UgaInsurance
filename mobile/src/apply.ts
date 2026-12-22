import { Platform } from 'react-native';
import { API_URL, ApiError, call, INSURER } from './api';
import { token } from './session';

/** Applying for cover (UC-02): types and calls for the proposal form and the application. */

export type FieldType = 'text' | 'number' | 'date' | 'select' | 'boolean' | 'photo' | 'document' | 'national_id';

export type Field = {
  key: string; label: string; type: FieldType; required: boolean; options: string[]; materialFact: boolean;
  whyAsked: string | null; warning: string | null; health: boolean; help: string | null;
};

export type Form = { productId: string; title: string; category: string; beneficiaries: 'none' | 'offered' | 'required'; fields: Field[] };

export type Beneficiary = {
  id?: string; firstName: string; middleName?: string | null; surname: string; relationship: string; phone?: string | null;
  sharePercent: number;
};

export type Doc = {
  id: string; fieldKey: string | null; kind: string; contentType: string; sizeBytes: number; takenAt: string | null;
  lat: number | null; lng: number | null; health: boolean; url: string; createdAt: string;
};

export type FrequencyOption = { frequency: string; instalmentUgx: number; payments: number; totalUgx: number };

export type Quote = {
  id: string; premiumUgx: number; sumInsuredUgx: number; excessUgx: number; insuredSummary: string;
  terms: { benefits?: string[]; limits?: string[]; conditions?: string[]; exclusions?: string[] };
  frequencyOptions: FrequencyOption[]; coverStart: string; validUntil: string; issuedBy: string | null;
  issuedByRole: string | null; status: string; createdAt: string;
};

export type Renewal = {
  policyId: string; policyNumber: string; endsOn: string; lastPremiumUgx: number; lastSumInsuredUgx: number; lastExcessUgx: number;
  lastTerms: Quote['terms']; lastVersionId: string; wordingChanged: boolean; servedTerms: string[]; note: string | null;
};

export type Stage = { key: string; label: string; state: 'done' | 'current' | 'todo' | 'stopped' };

export type Application = {
  id: string; number: string; productId: string; productTitle: string; category: string; contentVersionId: string;
  status: string; stage: string; stages: Stage[]; answers: Record<string, unknown>; nationalId: string | null;
  documents: Doc[]; beneficiariesMode: 'none' | 'offered' | 'required'; beneficiaries: Beneficiary[]; missing: string[];
  infoRequest: { note: string; requestedAt: string; dueAt: string; reply: string | null; repliedAt: string | null } | null;
  quote: Quote | null;
  decline: { reason: string; guideline: string; reapplyAfter: string | null; howToComplain: string } | null;
  submittedAt: string | null; createdAt: string; updatedAt: string | null;
  renewal: Renewal | null;
};

export type ApplicationRow = { id: string; number: string; productId: string; productTitle: string; status: string; stage: string; updatedAt: string; renewsPolicyId: string | null };

/** A day still to come, as the API sends it (2027-02-01): a renewal is paid before its cover starts. */
export function inFuture(day: string): boolean {
  const d = new Date();
  return day > `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export const RELATIONSHIPS = ['spouse', 'child', 'parent', 'sibling', 'other relative', 'friend', 'other'];

async function signedIn(): Promise<string> {
  const t = await token();
  if (!t) throw new ApiError(401, 'sign_in_required', 'Log in to apply.');
  return t;
}

export const apply = {
  form: (productId: string) => call<Form>('GET', `/v1/products/${productId}/form`),
  start: async (productId: string, versionId?: string) =>
    call<Application>('POST', '/v1/applications', { productId, versionId }, await signedIn()),
  mine: async () => call<ApplicationRow[]>('GET', '/v1/applications', undefined, await signedIn()),
  get: async (id: string) => call<Application>('GET', `/v1/applications/${id}`, undefined, await signedIn()),
  save: async (id: string, answers: Record<string, unknown>) =>
    call<Application>('PATCH', `/v1/applications/${id}`, { answers }, await signedIn()),
  beneficiaries: async (id: string, people: Beneficiary[]) =>
    call<Application>('PUT', `/v1/applications/${id}/beneficiaries`, people, await signedIn()),
  removeFile: async (id: string, documentId: string) =>
    call<Application>('DELETE', `/v1/applications/${id}/files/${documentId}`, undefined, await signedIn()),
  submit: async (id: string, declaration: boolean) =>
    call<Application>('POST', `/v1/applications/${id}/submit`, { declaration }, await signedIn()),
  reply: async (id: string, note: string) => call<Application>('POST', `/v1/applications/${id}/reply`, { note }, await signedIn()),
  withdraw: async (id: string) => call<Application>('POST', `/v1/applications/${id}/withdraw`, undefined, await signedIn()),
};

export type Picked = { uri: string; name: string; type: string; takenAt?: string; lat?: number; lng?: number };

/** Sends one photo or document (FR-P-02); a photo of what is insured carries its time and place. */
export async function upload(id: string, file: Picked, fieldKey: string | null, medical = false): Promise<Doc> {
  const t = await signedIn();
  const body = new FormData();
  if (Platform.OS === 'web') {
    const blob = await (await fetch(file.uri)).blob();
    body.append('file', blob, file.name);
  } else {
    body.append('file', { uri: file.uri, name: file.name, type: file.type } as unknown as Blob);
  }
  if (fieldKey) body.append('fieldKey', fieldKey);
  if (file.takenAt) body.append('takenAt', file.takenAt);
  if (file.lat !== undefined && file.lng !== undefined) {
    body.append('lat', String(file.lat));
    body.append('lng', String(file.lng));
  }
  if (medical) body.append('medical', 'true');
  let res: Response;
  try {
    res = await fetch(`${API_URL}/v1/applications/${id}/files`, {
      method: 'POST', headers: { 'X-Insurer': INSURER, Authorization: `Bearer ${t}` }, body,
    });
  } catch {
    throw new ApiError(0, 'offline', 'No connection. Your other answers are saved; try the upload again.');
  }
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new ApiError(res.status, data.code ?? 'error', data.message ?? 'The upload did not work. Try again.', data.field);
  return data as Doc;
}

/** A signed file link is relative to the API. */
export function fileUrl(doc: Doc): string {
  return `${API_URL}${doc.url}`;
}

export function ugx(n: number): string {
  return 'UGX ' + Math.round(n).toLocaleString('en-UG');
}

export const FREQUENCY_NAMES: Record<string, string> = {
  yearly: 'Yearly', half_yearly: 'Half-yearly', quarterly: 'Quarterly', monthly: 'Monthly',
};

export function longDate(iso: string): string {
  return new Date(iso.length === 10 ? iso + 'T12:00:00' : iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}
