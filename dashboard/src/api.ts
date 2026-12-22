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
  pendingChange: PendingChange | null; graceDays: number; pauseDays: number; cancelAfterDays: number; claimTypes: ClaimType[]
}

export type ClaimDocLine = { key: string; label: string; kind: string; required: boolean; photo?: boolean }
export type ClaimType = { code: string; label: string; health: boolean; description: string; checklist: ClaimDocLine[] }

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

// ---- applications (Day 5) ----

export type Reading = { readPercent: number; understood: number; checks: number } | null

export type QueueRow = {
  id: string; number: string; client: string; product: string; reading: Reading; status: string; stage: string
  waitingSeconds: number; clockPaused: boolean; submittedAt: string | null; assignedTo: string | null; mine: boolean
  health: boolean; healthHidden: boolean
}

export type AppDocument = {
  id: string; fieldKey: string | null; kind: string; contentType: string; sizeBytes: number; takenAt: string | null
  lat: number | null; lng: number | null; health: boolean; url: string; createdAt: string
}

export type FrequencyOption = { frequency: string; instalmentUgx: number; payments: number; totalUgx: number }

export type AppQuote = {
  id: string; premiumUgx: number; sumInsuredUgx: number; excessUgx: number; insuredSummary: string
  terms: Record<string, string[]>; frequencyOptions: FrequencyOption[]; coverStart: string; validUntil: string
  issuedBy: string | null; issuedByRole: string | null; status: string; createdAt: string
}

export type StaffApplication = {
  id: string; number: string; productId: string; product: string; category: string; status: string; stage: string
  applicant: { name: string; phone: string; language: string; nationalId: string | null } | null
  answers: { key: string; label: string; type: string; materialFact: boolean; health: boolean; value: unknown; hidden: boolean }[]
  documents: AppDocument[]; hiddenDocuments: number; beneficiariesMode: string
  beneficiaries: { id: string; firstName: string; middleName: string | null; surname: string; relationship: string; phone: string | null; sharePercent: number }[]
  reading: Reading
  infoRequest: { note: string; requestedAt: string; dueAt: string; reply: string | null; repliedAt: string | null } | null
  quotes: AppQuote[]
  pendingDecline: { proposedBy: string | null; reason: string; guideline: string; reapplyAfter: string | null; approvalId: string; mine: boolean } | null
  decline: { reason: string; guideline: string; reapplyAfter: string | null } | null
  events: { from: string | null; to: string; actor: string; note: string | null; at: string }[]
  health: boolean; healthHidden: boolean; assignedTo: string | null; mine: boolean; canTake: boolean; canDecide: boolean
  canRequestInfo: boolean; frequencyPreview: FrequencyOption[]; suggestedTerms: Record<string, string[]>
  waitingSeconds: number; submittedAt: string | null
  renewal: Renewal | null
}

export type Renewal = {
  policyId: string; policyNumber: string; endsOn: string; lastPremiumUgx: number; lastSumInsuredUgx: number; lastExcessUgx: number
  lastTerms: Record<string, string[]>; lastVersionId: string; wordingChanged: boolean; servedTerms: string[]; note: string | null
}

export const ugx = (n: number) => 'UGX ' + Math.round(n).toLocaleString('en-UG')

/** "3 hours", "2 days": time with the insurer, without time waiting for the client. */
export const waited = (seconds: number) => {
  const h = seconds / 3600
  if (h < 1) return `${Math.max(1, Math.round(seconds / 60))} min`
  if (h < 24) return `${Math.round(h)} hour${Math.round(h) === 1 ? '' : 's'}`
  const d = Math.round(h / 24)
  return `${d} day${d === 1 ? '' : 's'}`
}

export const stageTone = (status: string): 'live' | 'back' | 'done' | 'waiting' | 'draft' =>
  status === 'quoted' ? 'live' : status === 'declined' ? 'back' : status === 'submitted' ? 'done'
    : status === 'decline_awaiting_approval' || status === 'info_requested' ? 'waiting' : 'draft'


// ---- claims (Day 7) ----

export type ClaimQueueRow = {
  id: string; claimNo: string; clientName: string; productTitle: string; typeLabel: string; status: string; stage: string
  waitingSeconds: number; late: boolean; overdue: boolean; docsRequested: boolean; health: boolean; healthHidden: boolean
  assignedTo: string | null; mine: boolean; amountClaimedUgx: number | null; targetDueAt: string | null; reportedAt: string
}

export type ClaimDocument = {
  id: string; kind: string; requirementKey: string | null; contentType: string; sizeBytes: number; takenAt: string | null
  lat: number | null; lng: number | null; health: boolean; addedBy: string; url: string; createdAt: string
}

export type ClaimMessage = { id: string; senderType: string; senderName: string; body: string; sentAt: string; mine: boolean; read: boolean }

export type StaffClaim = {
  id: string; claimNo: string; type: string; typeLabel: string; status: string; stage: string
  applicant: { name: string; phone: string; language: string } | null
  policy: { id: string; number: string; status: string; sumInsuredUgx: number; excessUgx: number; startDate: string; endDate: string; insuredSummary: string }
  incidentAt: string; lat: number | null; lng: number | null; description: string | null; amountClaimedUgx: number | null
  deadline: string; late: boolean; outsideCover: boolean; health: boolean; healthHidden: boolean; assignedTo: string | null
  mine: boolean; canTake: boolean; canDecide: boolean; canMarkPaid: boolean
  docsRequest: { note: string; requestedAt: string; dueAt: string | null; reply: string | null; repliedAt: string | null } | null
  checklist: { key: string; label: string; required: boolean; provided: boolean }[]
  documents: ClaimDocument[]; hiddenDocuments: number
  findings: { id: string; partyType: string; partyName: string; reportDate: string; recommendation: string; recordedBy: string | null; reportDocumentId: string | null }[]
  messages: ClaimMessage[]
  beneficiaries: { id: string; firstName: string; surname: string; relationship: string; sharePercent: number }[]
  beneficiaryContacts: { name: string; phone: string | null }[]
  events: { from: string | null; to: string; by: string; reason: string | null; at: string }[]
  pendingDecline: { proposedBy: string | null; clause: string; reason: string; approvalId: string; mine: boolean } | null
  pendingPayout: { lossUgx: number; excessUgx: number; payoutUgx: number; approvalId: string } | null
  decision: { outcome: string; amountApprovedUgx: number | null; excessUgx: number | null; assessedLossUgx: number | null; clause: string | null; reason: string | null } | null
  delayReason: string | null; waitingSeconds: number; overdue: boolean; targetDueAt: string | null; yourLimitUgx: number
  paidReference: string | null; reportedAt: string
}

export const claimTone = (status: string): 'live' | 'back' | 'done' | 'waiting' | 'draft' =>
  status === 'approved' || status === 'paid' ? 'live' : status === 'declined' ? 'back' : status === 'reported' ? 'done'
    : status === 'decline_awaiting_approval' || status === 'documents_requested' ? 'waiting' : 'draft'

// ---- client records (Day 9) ----

export type ClientFound = { id: string; name: string; maskedPhone: string; status: string }

export type ClientRecord = {
  id: string; name: string; phone: string; language: string; maskedNationalId: string | null; hasNationalId: boolean
  status: string; registeredAt: string
  policies: { id: string; number: string; productTitle: string; status: string; sumInsuredUgx: number }[]
  claims: { id: string; claimNo: string; typeLabel: string; status: string; stage: string; healthHidden: boolean; reportedAt: string }[]
  recentViews: { staffName: string; reason: string; fullIdShown: boolean; at: string }[]
}

// ---- complaints and data requests (Day 9) ----

export type ComplaintRow = {
  id: string; ref: string; clientName: string; preview: string; status: string; replyBy: string; dueSoon: boolean
  overdue: boolean; handledBy: string | null; createdAt: string
}

export type ComplaintDetail = {
  id: string; ref: string; clientName: string; clientPhone: string | null; body: string; status: string; replyBy: string
  dueSoon: boolean; overdue: boolean; response: string | null; handledBy: string | null; escalatedTo: string | null
  escalatedAt: string | null; respondedAt: string | null; claimId: string | null; createdAt: string
  canRespond: boolean; canEscalate: boolean; canClose: boolean
}

export type DataRequestRow = {
  id: string; ref: string; type: string; clientName: string; status: string; dueAt: string; dueSoon: boolean; overdue: boolean
  health: boolean; identityChecked: boolean; routedTo: string | null; createdAt: string
}

export type DataRequestDetail = {
  id: string; ref: string; type: string; clientId: string; clientName: string; status: string; dueAt: string; dueSoon: boolean
  overdue: boolean; health: boolean; details: string | null; detailsHidden: boolean; identityChecked: boolean
  routedTo: string | null; letter: string | null; copyReady: boolean; createdAt: string
  canVerify: boolean; canRoute: boolean; canComplete: boolean; canCorrectProfile: boolean
}

export const TYPE_LABEL: Record<string, string> = { copy: 'Copy of data', correction: 'Correction', deletion: 'Deletion' }

// ---- audit log (Day 9) ----

export type AuditLine = { seq: number; action: string; actor: string; role: string | null; entity: string; entityId: string | null
  details: Record<string, unknown>; at: string }
export type AuditPage = { lines: AuditLine[]; next: number | null }

// ---- team (Day 9) ----

export type TeamMember = {
  id: string; name: string; email: string; role: string; limitUgx: number; ceilingUgx: number; removed: boolean
  health: boolean; healthEligible: boolean; pending: { id: string; action: string; summary: string; requestedBy: string }[]
}

export type SignInSettings = { provider: string; domain: string; issuer: string; audience: string; clientId: string; requireSecondFactor: boolean }
export type SignInView = { current: SignInSettings | null; pending: { id: string; summary: string }[] }

// ---- finance (Day 9) ----

export type FinanceSummary = { receivedThisMonthUgx: number; paymentsThisMonth: number; receivedLast30DaysUgx: number; failedLast30Days: number
  timedOutLast30Days: number; unmatchedOpen: number; unmatchedOpenUgx: number }
export type FailedPayment = { id: string; reference: string; policyNumber: string; clientName: string; amountUgx: number; provider: string
  status: string; reason: string | null; at: string }
export type UnmatchedPayment = { id: string; provider: string; reference: string | null; providerReference: string | null; amountUgx: number | null
  payerPhone: string | null; status: string; note: string | null; receivedAt: string }
