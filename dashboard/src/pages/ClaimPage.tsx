import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'
import { api, ApiError, claimTone, date, ugx, waited } from '../api'
import type { StaffClaim } from '../api'
import { Badge } from '../components/Layout'

type Modal = 'docs' | 'approve' | 'decline' | 'finding' | 'delay' | 'paid' | null
const PARTIES: [string, string][] = [['loss_adjuster', 'Loss adjuster'], ['loss_assessor', 'Loss assessor'], ['investigator', 'Investigator']]
const kind = (k: string) => k.replaceAll('_', ' ')

/**
 * Figma 71 · Claim assessment, 73b · no health access. The officer asks for documents, records
 * what an adjuster found, approves with the loss and excess or proposes a decline that cites the
 * policy clause (FR-C-05, FR-C-07, FR-C-10, FR-C-11, FR-C-14). Above their limit a claims manager
 * must agree; a decline needs a second officer. Without the health-data permission, claims with
 * health details stay hidden and cannot be worked on (FR-S-18).
 */
export function ClaimPage() {
  const { id } = useParams()
  const [claim, setClaim] = useState<StaffClaim | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [toast, setToast] = useState<string | null>(null)
  const [modal, setModal] = useState<Modal>(null)
  const [text, setText] = useState('')

  useEffect(() => {
    api<StaffClaim>('GET', `/staff/claims/${id}`).then(setClaim).catch((e: ApiError) => setError(e.message))
  }, [id])

  if (!claim) return <div className="stack">{error ? <p className="error">{error}</p> : <p className="muted">Loading…</p>}</div>

  const act = async (path: string, body: unknown, done: string) => {
    setError(null)
    try {
      setClaim(await api<StaffClaim>('POST', `/staff/claims/${claim.id}/${path}`, body))
      setModal(null)
      setText('')
      setToast(done)
    } catch (e) {
      setError((e as ApiError).message)
    }
  }
  const c = claim
  return (
    <div className="stack">
      <header className="page-head">
        <div>
          <p className="crumb"><Link className="link" to="/claims">‹ Claims</Link></p>
          <h1>{c.claimNo} · {c.applicant?.name}</h1>
          <p className="muted">{c.typeLabel} · {c.policy.number} · reported {date(c.reportedAt)} · waiting {waited(c.waitingSeconds)} · {c.mine ? 'assigned to you' : c.assignedTo ? `assigned to ${c.assignedTo}` : 'not assigned yet'}</p>
        </div>
        <Badge tone={claimTone(c.status)}>{c.stage}</Badge>
      </header>
      {toast && <p className="note" role="status">{toast}</p>}
      {error && <p className="error" role="alert">{error}</p>}
      {c.healthHidden && (
        <div className="banner" style={{ background: '#fbe9d7' }}>
          <strong>Health details are hidden from you</strong>
          <span>This claim describes an illness, injury or treatment. Only a claims officer with the health-data permission can read, assess or decide it.</span>
        </div>
      )}
      {c.late && <div className="banner" style={{ background: '#fbe9d7' }}><strong>Reported late</strong><span>The report deadline was {date(c.deadline)}. A late claim is still assessed; the system never declines it for lateness.</span></div>}
      {c.outsideCover && <div className="banner" style={{ background: '#fbe9d7' }}><strong>Outside the cover dates</strong><span>The incident date is outside {date(c.policy.startDate)} to {date(c.policy.endDate)}. Check this before you decide.</span></div>}
      {c.pendingDecline && (
        <div className="banner" style={{ background: '#fbe9d7' }}>
          <strong>Decline waiting for a second officer</strong>
          <span>Proposed by {c.pendingDecline.proposedBy}: “{c.pendingDecline.reason}” · {c.pendingDecline.clause}</span>
          <span>{c.pendingDecline.mine ? 'Another officer must agree in Approvals before the client is told.' : <Link className="link" to="/approvals">Decide in Approvals ›</Link>}</span>
        </div>
      )}
      {c.pendingPayout && (
        <div className="banner" style={{ background: '#fbe9d7' }}>
          <strong>Payout of {ugx(c.pendingPayout.payoutUgx)} waiting for a claims manager</strong>
          <span>Loss {ugx(c.pendingPayout.lossUgx)} less excess {ugx(c.pendingPayout.excessUgx)}. This is above the officer's limit. The claim stays under assessment until it is agreed.</span>
        </div>
      )}

      <div className="review">
        <div className="stack">
          {!c.healthHidden && (
            <section className="panel-card">
              <h2>What happened</h2>
              <dl className="facts">
                <div><dt>Client</dt><dd>{c.applicant?.name} · {c.applicant?.phone}</dd></div>
                <div><dt>Happened</dt><dd>{new Date(c.incidentAt).toLocaleString('en-GB')}</dd></div>
                {c.lat !== null && <div><dt>Place</dt><dd>{c.lat.toFixed(4)}, {c.lng?.toFixed(4)}</dd></div>}
                <div><dt>Claimed</dt><dd>{c.amountClaimedUgx != null ? ugx(c.amountClaimedUgx) : '—'}</dd></div>
                <div><dt>Report deadline</dt><dd>{date(c.deadline)}</dd></div>
              </dl>
              <p>{c.description}</p>
            </section>
          )}
          <section className="panel-card">
            <h2>The policy</h2>
            <dl className="facts">
              <div><dt>Policy</dt><dd>{c.policy.number} · {c.policy.status.replaceAll('_', ' ')}</dd></div>
              <div><dt>Cover</dt><dd>{c.policy.insuredSummary}</dd></div>
              <div><dt>Sum insured</dt><dd>{ugx(c.policy.sumInsuredUgx)}</dd></div>
              <div><dt>Excess</dt><dd>{ugx(c.policy.excessUgx)}</dd></div>
              <div><dt>Period</dt><dd>{date(c.policy.startDate)} to {date(c.policy.endDate)}</dd></div>
            </dl>
          </section>
          {c.beneficiaries.length > 0 && (
            <section className="panel-card">
              <h2>Who receives the payout</h2>
              <table className="plain-table"><tbody>
                {c.beneficiaries.map((b) => {
                  const phone = c.beneficiaryContacts.find((x) => x.name === `${b.firstName} ${b.surname}`.trim())?.phone
                  return <tr key={b.id}><td>{b.firstName} {b.surname}</td><td>{b.relationship}</td><td>{phone ?? ''}</td><td className="right"><strong>{b.sharePercent}%</strong></td></tr>
                })}
              </tbody></table>
            </section>
          )}
          {!c.healthHidden && (
            <section className="panel-card">
              <h2>Documents</h2>
              <ul className="plain">
                {c.checklist.map((l) => <li key={l.key}>{l.provided ? '✓' : l.required ? '✗' : '–'} {l.label}{l.required ? '' : ' (optional)'}</li>)}
              </ul>
              <div className="card-grid">
                {c.documents.map((d) => (
                  <a key={d.id} className="doc-card" href={d.url} target="_blank" rel="noreferrer">
                    {d.contentType.startsWith('image/') ? <img src={d.url} alt={kind(d.kind)} /> : <span className="doc-pdf">PDF</span>}
                    <strong>{kind(d.kind)}</strong>
                    <span className="small">{d.lat !== null ? `${d.lat.toFixed(4)}, ${d.lng?.toFixed(4)} · ${new Date(d.takenAt!).toLocaleString('en-GB')}` : date(d.createdAt)}{d.health ? ' · health' : ''}{d.addedBy === 'staff' ? ' · added by staff' : ''}</span>
                  </a>
                ))}
              </div>
              {c.docsRequest && <p className="small">Documents asked for {date(c.docsRequest.requestedAt)}: “{c.docsRequest.note}”{c.docsRequest.repliedAt ? ` · client replied ${date(c.docsRequest.repliedAt)}${c.docsRequest.reply ? `: ${c.docsRequest.reply}` : ''}` : ' · waiting for the client'}</p>}
              <p className="small">Links last 15 minutes; reopen the page for fresh ones.</p>
            </section>
          )}
          {!c.healthHidden && (
            <section className="panel-card">
              <h2>Adjuster findings</h2>
              {c.findings.length === 0 && <p className="muted">None recorded.</p>}
              {c.findings.map((f) => (
                <div key={f.id}><strong>{PARTIES.find((p) => p[0] === f.partyType)?.[1]} · {f.partyName}</strong> <span className="small">report of {date(f.reportDate)}, recorded by {f.recordedBy}</span><p>{f.recommendation}</p></div>
              ))}
            </section>
          )}
          {!c.healthHidden && (
            <section className="panel-card">
              <h2>Messages</h2>
              {c.messages.length === 0 && <p className="muted">No messages yet.</p>}
              {c.messages.map((m) => <p key={m.id}><strong>{m.mine ? 'You' : m.senderName}</strong> <span className="small">{new Date(m.sentAt).toLocaleString('en-GB')}</span><br />{m.body}</p>)}
              {c.status !== 'closed' && (
                <div className="form">
                  <label>Write to the client<textarea rows={3} value={text} onChange={(e) => setText(e.target.value)} maxLength={2000} /></label>
                  <button className="secondary" disabled={!text.trim()} onClick={() => act('messages', { body: text }, 'Message sent. The client gets an SMS saying there is a message, not what it says.')}>Send message</button>
                </div>
              )}
            </section>
          )}
          <section className="panel-card">
            <h2>History</h2>
            <ul className="plain">
              {c.events.map((e, i) => <li key={i}>{date(e.at)} · {e.by}: {e.from ? `${e.from.replaceAll('_', ' ')} → ` : ''}{e.to.replaceAll('_', ' ')}{e.reason ? ` · “${e.reason}”` : ''}</li>)}
            </ul>
          </section>
        </div>

        <aside className="stack">
          {c.decision && (
            <section className="panel-card">
              <h2>Decision</h2>
              {c.decision.outcome === 'declined'
                ? <p>Declined under {c.decision.clause}. {c.decision.reason}</p>
                : <p>Loss {ugx(c.decision.assessedLossUgx ?? 0)} less excess {ugx(c.decision.excessUgx ?? 0)} = <strong>{ugx(c.decision.amountApprovedUgx ?? 0)}</strong>{c.paidReference ? ` · paid, ref ${c.paidReference}` : ''}</p>}
            </section>
          )}
          {c.canTake && <button className="primary" onClick={() => act('take', {}, 'Assigned to you. The claim is now under assessment.')}>Take this claim</button>}
          {c.mine && !c.healthHidden && ['reported', 'under_assessment', 'documents_requested'].includes(c.status) && (
            <>
              {c.canDecide && <button className="primary" onClick={() => setModal('approve')}>Approve with an amount</button>}
              {c.status !== 'documents_requested' && <button className="secondary" onClick={() => setModal('docs')}>Request documents</button>}
              <button className="secondary" onClick={() => setModal('finding')}>Record adjuster findings</button>
              {(c.overdue || c.late) && <button className="secondary" onClick={() => setModal('delay')}>Write a reason for the delay</button>}
              {c.canDecide && <button className="link danger" onClick={() => setModal('decline')}>Decline, citing a clause</button>}
            </>
          )}
          {c.canMarkPaid && <button className="primary" onClick={() => setModal('paid')}>Mark as paid</button>}
          <p className="small">Your limit to approve a payout alone is {ugx(c.yourLimitUgx)}. Above it a claims manager must agree. Every decision and the reason are saved in the audit log with your name.</p>
        </aside>
      </div>
      {modal === 'docs' && <Dialog title="Request documents" help="Say what is needed and why. The client sees this in the app and gets an SMS. The target clock stops until they reply."
        fields={[{ key: 'note', label: 'What is needed, and why', area: true, min: 10 }, { key: 'dueDays', label: 'Reply within (days)', init: '7', number: true }]}
        send="Send request" onClose={() => setModal(null)} onSend={(v) => act('request-documents', { note: v.note, dueDays: Number(v.dueDays) }, 'Request sent. The clock is paused until the client replies.')} />}
      {modal === 'approve' && <Dialog title="Approve the claim" help={`Enter the loss you assessed. The excess (${ugx(c.policy.excessUgx)} on this policy unless you change it) is taken off. Above ${ugx(c.yourLimitUgx)} a claims manager must agree.`}
        fields={[{ key: 'lossUgx', label: 'Assessed loss (UGX)', number: true, min: 1 }, { key: 'excessUgx', label: 'Excess (UGX)', init: String(c.policy.excessUgx), number: true }]}
        send="Approve" onClose={() => setModal(null)} onSend={(v) => act('approve', { lossUgx: Number(v.lossUgx.replace(/\D/g, '')), excessUgx: Number(v.excessUgx.replace(/\D/g, '')) }, 'Done. If the payout is above your limit it now waits for a claims manager.')} />}
      {modal === 'decline' && <Dialog title="Decline the claim" help="A second officer must agree before the client is told. Name the policy clause and write the reason in plain words: the client reads it as you write it."
        fields={[{ key: 'clause', label: 'Policy clause it relies on', min: 2 }, { key: 'reason', label: 'Reason for the client', area: true, min: 20 }]}
        send="Send for a second opinion" onClose={() => setModal(null)} onSend={(v) => act('decline', v, 'Decline sent for review by a second officer.')} />}
      {modal === 'finding' && <Dialog title="Record adjuster findings" help="Loss adjusters, assessors and investigators have no accounts here. Write down what they found."
        fields={[{ key: 'partyType', label: 'Who', choices: PARTIES }, { key: 'partyName', label: 'Name of the person or firm', min: 2 },
          { key: 'reportDate', label: 'Date of their report', date: true }, { key: 'recommendation', label: 'Their recommendation', area: true, min: 10 }]}
        send="Save findings" onClose={() => setModal(null)} onSend={(v) => act('findings', v, 'Findings saved.')} />}
      {modal === 'delay' && <Dialog title="Reason for the delay" help="The client reads this in the app."
        fields={[{ key: 'reason', label: 'Why it is taking longer', area: true, min: 10 }]}
        send="Tell the client" onClose={() => setModal(null)} onSend={(v) => act('delay-reason', v, 'The client has been told.')} />}
      {modal === 'paid' && <Dialog title="Mark as paid" help="Enter the reference from the payout. The mobile money payout itself is not built yet; this records that it was made."
        fields={[{ key: 'reference', label: 'Payment reference', min: 3 }]}
        send="Mark as paid" onClose={() => setModal(null)} onSend={(v) => act('mark-paid', v, 'Marked as paid. The client is told.')} />}
    </div>
  )
}

type FieldSpec = { key: string; label: string; area?: boolean; min?: number; init?: string; number?: boolean; date?: boolean; choices?: [string, string][] }

function Dialog({ title, help, fields, send, onClose, onSend }: {
  title: string; help: string; fields: FieldSpec[]; send: string; onClose: () => void; onSend: (v: Record<string, string>) => void
}) {
  const [v, setV] = useState<Record<string, string>>(() => Object.fromEntries(fields.map((f) =>
    [f.key, f.init ?? (f.choices ? f.choices[0][0] : f.date ? new Date().toISOString().slice(0, 10) : '')])))
  const ok = fields.every((f) => (v[f.key] ?? '').trim().length >= (f.min ?? 0))
  return (
    <div className="modal-back" role="dialog" aria-modal="true" aria-label={title}>
      <div className="modal">
        <h2>{title}</h2>
        <p className="muted">{help}</p>
        {fields.map((f) => (
          <label key={f.key}>{f.label}
            {f.area ? <textarea rows={4} value={v[f.key]} onChange={(e) => setV({ ...v, [f.key]: e.target.value })} maxLength={1000} />
              : f.choices ? <select value={v[f.key]} onChange={(e) => setV({ ...v, [f.key]: e.target.value })}>{f.choices.map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
              : <input type={f.date ? 'date' : 'text'} inputMode={f.number ? 'numeric' : undefined} value={v[f.key]} onChange={(e) => setV({ ...v, [f.key]: e.target.value })} />}
          </label>
        ))}
        <div className="actions">
          <button className="secondary" onClick={onClose}>Cancel</button>
          <button className="primary" disabled={!ok} onClick={() => onSend(v)}>{send}</button>
        </div>
      </div>
    </div>
  )
}
