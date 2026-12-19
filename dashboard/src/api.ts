import { INSURER, oidc } from './auth'

/** An error in the API's shape (SDD 3.4.3). */
export class ApiError extends Error {
  status: number
  code: string
  field?: string
  constructor(status: number, code: string, message: string, field?: string) {
    super(message)
    this.status = status
    this.code = code
    this.field = field
  }
}

/** Calls the API as the signed-in staff member (through Vite's proxy in development). */
export async function api<T>(method: string, path: string, body?: unknown): Promise<T> {
  const user = await oidc.getUser()
  const res = await fetch(`/v1${path}`, {
    method,
    headers: {
      'Content-Type': 'application/json',
      'X-Insurer': INSURER,
      ...(user ? { Authorization: `Bearer ${user.access_token}` } : {}),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  if (res.status === 204) return undefined as T
  const data = await res.json().catch(() => ({}))
  if (!res.ok) throw new ApiError(res.status, data.code ?? 'error', data.message ?? 'Something went wrong', data.field ?? undefined)
  return data as T
}

export type Person = { id: string; name: string; role: string }

export type VersionRef = { id: string; versionNo: number; status: string; publishedAt: string | null; submittedAt: string | null }

export type PendingChange = {
  changeId: string; version: number; status: string; activeFrom: string | null; requestedAt: string
  proposed: Record<string, unknown>
}

export type ProductRow = {
  id: string; code: string; name: string; summary: string | null; category: string; businessClass: string
  claimNoticeDays: number; paymentFrequencies: string[]; live: VersionRef | null; open: VersionRef | null
  pendingChange: PendingChange | null
}

export type Point = { tone: string; label: string; text: string }

export type CheckData = { question: string; options: string[]; correctIndex: number; explanation: string }

export type CardData = {
  id?: string; position?: number; type: string; eyebrow: string | null; title: string; body: string; points: Point[]
  example: string | null; clauseRef: string | null; keyFact: boolean; critical: boolean; words?: number; check: CheckData | null
}

export type Flag = {
  id: string; term: string; status: string; resolution: string | null; note: string | null
  covered: { cardId: string; position: number; title: string; text: string }
  notCovered: { cardId: string; position: number; title: string; text: string }
  resolvedBy: Person | null; resolvedAt: string | null
}

export type ChecklistItem = { key: string; label: string; ok: boolean; detail: string | null }

export type Version = {
  id: string; productId: string; productName: string; language: string; versionNo: number; status: string
  title: string; policyWording: string | null; threePoints: string[]
  createdBy: Person | null; submittedBy: Person | null; submittedAt: string | null
  approvedBy: Person | null; approvedAt: string | null; publishedAt: string | null; publishAt: string | null
  reviewNote: string | null; sentBackBy: Person | null; sentBackAt: string | null; updatedAt: string | null
  keyFacts: number; detailCards: number; checks: number; minutesToRead: number
  cards: CardData[]; flags: Flag[]; checklist: ChecklistItem[]; history: VersionRef[]
}

export type ApprovalRow = {
  id: string; action: string; title: string; detail: string | null; reason: string; why: string
  askedBy: { name: string; role: string } | null; requestedAt: string; amountUgx: number | null
  status: string; decidedBy: { name: string; role: string } | null; decisionReason: string | null; decidedAt: string | null
}

export const ROLE = (r: string) => ({
  underwriter: 'Underwriter', claims_officer: 'Claims officer', claims_manager: 'Claims manager',
  content_editor: 'Content editor', compliance_officer: 'Compliance officer', finance_officer: 'Finance officer',
  administrator: 'Administrator',
} as Record<string, string>)[r] ?? r

export const date = (iso: string | null) =>
  iso ? new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' }) : ''

export const ago = (iso: string | null) => {
  if (!iso) return ''
  const mins = Math.round((Date.now() - new Date(iso).getTime()) / 60000)
  if (mins < 1) return 'just now'
  if (mins < 60) return `${mins} min`
  if (mins < 60 * 24) return `${Math.round(mins / 60)} h`
  const days = Math.round(mins / 1440)
  return `${days} day${days === 1 ? '' : 's'}`
}
