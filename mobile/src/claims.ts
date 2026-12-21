import { Platform } from 'react-native';
import { API_URL, ApiError, call, INSURER } from './api';
import { Picked } from './apply';
import { token } from './session';

/** Reporting and following a claim (UC-04): the guide, the report, files, messages and the stages. */

export type CheckItem = { key: string; label: string; kind: string; required: boolean; photo: boolean };
export type GuideType = { code: string; label: string; description: string; health: boolean; checklist: CheckItem[] };

export type Guide = {
  policyId: string; policyNumber: string; productTitle: string; noticeDays: number; coverStart: string; coverEnd: string;
  canClaim: boolean; cannotClaimReason: string | null; incidentDate: string | null; deadline: string | null;
  daysLeft: number | null; late: boolean; deadlineSoon: boolean; outsideCover: boolean; types: GuideType[];
};

export type ChecklistLine = CheckItem & { provided: boolean };
export type ClaimDoc = {
  id: string; kind: string; requirementKey: string | null; contentType: string; sizeBytes: number; takenAt: string | null;
  health: boolean; addedBy: 'client' | 'staff'; url: string; createdAt: string;
};
export type Msg = { id: string; senderType: 'client' | 'staff'; senderName: string; body: string; sentAt: string; mine: boolean; read: boolean };
export type Stage = { key: string; label: string; state: 'done' | 'current' | 'todo' | 'stopped' };
export type Decision = {
  outcome: 'approved' | 'paid' | 'declined'; amountApprovedUgx: number | null; excessUgx: number | null;
  assessedLossUgx: number | null; clause: string | null; reason: string | null; howToComplain: string | null;
  decidedAt: string; paidAt: string | null;
};

export type Claim = {
  id: string; claimNo: string; policyId: string; policyNumber: string; productTitle: string; type: string; typeLabel: string;
  status: string; stage: string; stages: Stage[]; incidentAt: string; description: string; amountClaimedUgx: number | null;
  deadline: string; late: boolean; reportedAt: string;
  docsRequest: { note: string; requestedAt: string; dueAt: string | null; reply: string | null; repliedAt: string | null } | null;
  checklist: ChecklistLine[]; documents: ClaimDoc[]; messages: Msg[]; decision: Decision | null; delayReason: string | null;
  canAddFiles: boolean; canMessage: boolean; updatedAt: string;
  /** Until when a declined claim can be sent for review (FR-C-12); null when it cannot. */
  reviewUntil: string | null; reviewRequested: boolean;
  beneficiaries: { id: string; firstName: string; surname: string; relationship: string; sharePercent: number }[];
};

export type ClaimRow = {
  id: string; claimNo: string; productTitle: string; typeLabel: string; status: string; stage: string; late: boolean;
  reportedAt: string; unreadMessages: number;
};

async function signedIn(): Promise<string> {
  const t = await token();
  if (!t) throw new ApiError(401, 'sign_in_required', 'Log in to continue.');
  return t;
}

export const claims = {
  guide: async (policyId: string, incidentDate?: string) =>
    call<Guide>('GET', `/v1/policies/${policyId}/claim-guide${incidentDate ? `?incidentDate=${incidentDate}` : ''}`, undefined, await signedIn()),
  /** The draft ID is also the Idempotency-Key, so a retried send makes no second claim (FR-C-03). */
  report: async (draftId: string, body: { policyId: string; type: string; incidentAt: string; description: string; amountClaimedUgx?: number }) =>
    call<Claim>('POST', '/v1/claims', { clientDraftId: draftId, ...body }, await signedIn(), { 'Idempotency-Key': draftId }),
  mine: async () => call<ClaimRow[]>('GET', '/v1/claims', undefined, await signedIn()),
  get: async (id: string) => call<Claim>('GET', `/v1/claims/${id}`, undefined, await signedIn()),
  documentsSent: async (id: string, note: string) =>
    call<Claim>('POST', `/v1/claims/${id}/documents-sent`, { note }, await signedIn()),
  requestReview: async (id: string, why: string) => call<Claim>('POST', `/v1/claims/${id}/review`, { why }, await signedIn()),
  message: async (id: string, body: string) => call<Claim>('POST', `/v1/claims/${id}/messages`, { body }, await signedIn()),
};

/** A new ID for a claim the phone is about to send; the same one is used for every retry. */
export function newDraftId(): string {
  return `d-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 12)}`;
}

/** Sends one photo or document for a claim; a damage photo carries its time and place (FR-C-03). */
export async function uploadClaimFile(id: string, file: Picked, item: CheckItem | null): Promise<Claim> {
  const t = await signedIn();
  const body = new FormData();
  if (Platform.OS === 'web') {
    const blob = await (await fetch(file.uri)).blob();
    body.append('file', blob, file.name);
  } else {
    body.append('file', { uri: file.uri, name: file.name, type: file.type } as unknown as Blob);
  }
  if (item) {
    body.append('requirementKey', item.key);
    body.append('kind', item.kind);
  }
  if (file.takenAt) body.append('takenAt', file.takenAt);
  if (file.lat !== undefined && file.lng !== undefined) {
    body.append('lat', String(file.lat));
    body.append('lng', String(file.lng));
  }
  let res: Response;
  try {
    res = await fetch(`${API_URL}/v1/claims/${id}/files`, {
      method: 'POST', headers: { 'X-Insurer': INSURER, Authorization: `Bearer ${t}` }, body,
    });
  } catch {
    throw new ApiError(0, 'offline', 'No connection. Your claim is saved; try the upload again.');
  }
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new ApiError(res.status, data.code ?? 'error', data.message ?? 'The upload did not work. Try again.', data.field);
  return data as Claim;
}

export function claimFileUrl(doc: ClaimDoc): string {
  return `${API_URL}${doc.url}`;
}

/** Whole days between two dates written YYYY-MM-DD, counted from the local calendar. */
export function isoDaysAgo(days: number): string {
  const d = new Date();
  d.setDate(d.getDate() - days);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}
