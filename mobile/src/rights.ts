import { ApiError, call } from './api';
import { token } from './session';

/** Complaints and requests about a person's own data (FR-S-14, FR-A-05), and the answers to them. */

export type ComplaintView = {
  id: string; ref: string; body: string; status: string; stage: string; replyBy: string; response: string | null
  respondedAt: string | null; claimNo: string | null; ifNotSatisfied: string; createdAt: string
};

export type DataRequestView = {
  id: string; ref: string; type: 'copy' | 'correction' | 'deletion'; status: string; stage: string; dueAt: string
  letter: string | null; copyReady: boolean; createdAt: string
};

async function signedIn(): Promise<string> {
  const t = await token();
  if (!t) throw new ApiError(401, 'sign_in_required', 'Log in to continue.');
  return t;
}

export const rights = {
  complaints: async () => call<ComplaintView[]>('GET', '/v1/complaints', undefined, await signedIn()),
  complain: async (body: string) => call<ComplaintView>('POST', '/v1/complaints', { body }, await signedIn()),
  requests: async () => call<DataRequestView[]>('GET', '/v1/data-requests', undefined, await signedIn()),
  request: async (type: string, details: string, aboutHealth: boolean) =>
    call<DataRequestView>('POST', '/v1/data-requests', { type, details: details.trim() || undefined, aboutHealth }, await signedIn()),
};

export const REQUEST_LABEL: Record<string, string> = { copy: 'A copy of my data', correction: 'Correct my information', deletion: 'Delete my data' };
