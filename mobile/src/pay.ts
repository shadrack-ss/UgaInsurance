import { API_URL, ApiError, call } from './api';
import { Beneficiary, Quote, Renewal } from './apply';
import { token } from './session';

/** Signing and paying (UC-03): the summary, the SMS code, mobile money and the policy's money. */

export type Signing = {
  phone: string | null; sentAt: string | null; expiresAt: string | null; triesLeft: number;
  lockedUntil: string | null; resendAt: string | null;
};

export type Summary = {
  applicationId: string; number: string; productTitle: string; category: string; status: string; versionId: string;
  quote: Quote | null; frequency: string | null; firstPaymentUgx: number | null; coverStart: string | null;
  coverEnd: string | null; beneficiariesMode: 'none' | 'offered' | 'required'; beneficiaries: Beneficiary[];
  confirmedAt: string | null; quoteExpired: boolean; signing: Signing | null;
  policy: { id: string; number: string; status: string; firstPaymentUgx: number } | null;
  renewal: Renewal | null;
};

export type Payment = {
  id: string; policyId: string; policyNumber: string; reference: string; provider: 'mtn' | 'airtel'; providerLabel: string;
  payerPhone: string; amountUgx: number; status: 'initiated' | 'pending' | 'successful' | 'failed' | 'timed_out';
  statusLabel: string; failureReason: string | null; receiptNo: string | null; initiatedAt: string; paidAt: string | null;
  timedOutAt: string | null; canRetry: boolean; dueDate: string | null;
};

export type PolicyAccount = {
  id: string; number: string; status: string; statusLabel: string; productTitle: string; category: string;
  insuredSummary: string; sumInsuredUgx: number; excessUgx: number; startDate: string; endDate: string;
  signedAt: string | null; activatedAt: string | null; applicationId: string;
  breakdown: { yearlyPremiumUgx: number; frequency: string; payments: number; instalmentUgx: number; totalAYearUgx: number;
    extraForInstalmentsUgx: number; paidUgx: number; remainingUgx: number };
  schedule: { dueDate: string; amountUgx: number; status: 'due' | 'paid' | 'late' }[];
  payments: Payment[]; amountDueUgx: number | null; nextDueDate: string | null; openPayment: Payment | null;
};

export type PolicyRow = {
  id: string; number: string; productTitle: string; category: string; status: string; statusLabel: string;
  startDate: string; endDate: string; amountDueUgx: number | null;
};

export type Receipt = {
  receiptNo: string; policyNumber: string; productTitle: string; paidBy: string | null; payerPhone: string; amountUgx: number;
  providerLabel: string; providerReference: string | null; paidAt: string; coverFrom: string; coverTo: string;
  frequency: string; nextDueDate: string | null; nextAmountUgx: number | null;
};

async function signedIn(): Promise<string> {
  const t = await token();
  if (!t) throw new ApiError(401, 'sign_in_required', 'Log in to continue.');
  return t;
}

function key(): string {
  return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 12)}`;
}

export const sign = {
  summary: async (id: string) => call<Summary>('GET', `/v1/applications/${id}/summary`, undefined, await signedIn()),
  confirm: async (id: string, frequency: string) =>
    call<Summary>('POST', `/v1/applications/${id}/confirm`, { frequency, accepted: true }, await signedIn()),
  sendCode: async (id: string) => call<Summary>('POST', `/v1/applications/${id}/signing-code`, undefined, await signedIn()),
  sign: async (id: string, code: string) => call<Summary>('POST', `/v1/applications/${id}/sign`, { code }, await signedIn()),
};

export const pay = {
  policies: async () => call<PolicyRow[]>('GET', '/v1/policies', undefined, await signedIn()),
  policy: async (id: string) => call<PolicyAccount>('GET', `/v1/policies/${id}`, undefined, await signedIn()),
  /** One key per tap: a retried request after a dropped connection cannot charge twice (NFR-R-01). */
  start: async (policyId: string, provider: 'mtn' | 'airtel', phone?: string) =>
    call<Payment>('POST', `/v1/policies/${policyId}/payments`, { provider, phone: phone || undefined }, await signedIn(),
      { 'Idempotency-Key': key() }),
  get: async (id: string) => call<Payment>('GET', `/v1/payments/${id}`, undefined, await signedIn()),
  receipt: async (id: string) => call<Receipt>('GET', `/v1/payments/${id}/receipt`, undefined, await signedIn()),
};

/** Development only: answer the pretend mobile money prompt, as the payer would on their phone. */
export async function answerTestPrompt(reference: string, answer: 'approve' | 'decline' | 'insufficient_funds') {
  await fetch(`${API_URL}/dev/mobile-money/${reference}`, {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ answer }),
  });
}

/** MTN or Airtel, from a Ugandan number's prefix. */
export function networkOf(phone: string): 'mtn' | 'airtel' | null {
  const d = phone.replace(/\D/g, '');
  const local = d.startsWith('256') ? d.slice(3) : d.startsWith('0') ? d.slice(1) : d;
  const p = local.slice(0, 2);
  if (['76', '77', '78'].includes(p)) return 'mtn';
  if (['70', '74', '75'].includes(p)) return 'airtel';
  return null;
}

export function timeOf(iso: string): string {
  return new Date(iso).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' });
}

/** "a month", "a year" … after an amount. */
export function per(frequency: string): string {
  return ({ yearly: 'a year', half_yearly: 'every 6 months', quarterly: 'a quarter', monthly: 'a month' } as Record<string, string>)[frequency] ?? '';
}
