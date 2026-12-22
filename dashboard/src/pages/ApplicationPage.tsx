import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'
import { api, ApiError, date, stageTone, ugx, waited } from '../api'
import type { StaffApplication } from '../api'
import type { StaffMe } from '../auth'
import { Badge } from '../components/Layout'

const show = (v: unknown) => v === true ? 'Yes' : v === false ? 'No' : v === null || v === undefined || v === '' ? '—' : String(v)
const TERM_NAMES: Record<string, string> = { benefits: 'Benefits', limits: 'Limits', conditions: 'Conditions', exclusions: 'Exclusions' }

/**
 * Figma 34 · Application review, 34b · no health access, 34c · funeral cover with beneficiaries.
 * The underwriter asks for information, issues a quote or proposes a decline (FR-S-01, FR-P-04,
 * FR-P-12, FR-P-13). Without the health-data permission, health answers stay hidden and the
 * decision buttons are off; asking for information still works (FR-S-18).
 */
export function ApplicationPage({ me }: { me: StaffMe }) {
  const { id } = useParams()
  const [app, setApp] = useState<StaffApplication | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [modal, setModal] = useState<'info' | 'decline' | null>(null)
  const [toast, setToast] = useState<string | null>(null)

  useEffect(() => {
    api<StaffApplication>('GET', `/staff/applications/${id}`).then(setApp).catch((e: ApiError) => setError(e.message))
  }, [id])

  if (!app) return <div className="stack">{error ? <p className="error">{error}</p> : <p className="muted">Loading…</p>}</div>

  const act = async (path: string, body: unknown, done: string) => {
    setError(null)
    try {
      setApp(await api<StaffApplication>('POST', `/staff/applications/${app.id}/${path}`, body))
      setModal(null)
      setToast(done)
    } catch (e) {
      setError((e as ApiError).message)
    }
  }

  const material = app.answers.filter((a) => a.materialFact)
  const other = app.answers.filter((a) => !a.materialFact)
  return (
    <div className="stack">
      <header className="page-head">
        <div>
          <p className="crumb"><Link className="link" to="/applications">‹ Applications</Link></p>
          <h1>{app.number} · {app.applicant?.name}</h1>
          <p className="muted">{app.product} · sent {date(app.submittedAt)} · waiting {waited(app.waitingSeconds)} · {app.mine ? 'assigned to you' : app.assignedTo ? `assigned to ${app.assignedTo}` : 'not assigned yet'}</p>
        </div>
        <Badge tone={stageTone(app.status)}>{app.stage}</Badge>
      </header>
      {toast && <p className="note" role="status">{toast}</p>}
      {/* The form is far below: bring a refusal into view */}
      {error && <p className="error" role="alert" ref={(el) => el?.scrollIntoView({ block: 'center' })}>{error}</p>}
      {app.healthHidden && (
        <div className="banner" style={{ background: '#fbe9d7' }}>
          <strong>Health answers are hidden from you</strong>
          <span>This application has health information. Only an underwriter with the health-data permission can see it, quote or decline. You can still ask the client for information.</span>
        </div>
      )}
      {app.pendingDecline && (
        <div className="banner" style={{ background: '#fbe9d7' }}>
          <strong>Decline waiting for a second underwriter</strong>
          <span>Proposed by {app.pendingDecline.proposedBy}: “{app.pendingDecline.reason}” · {app.pendingDecline.guideline}</span>
          <span>{app.pendingDecline.mine ? 'Another underwriter must agree in Approvals before the client is told.' : <Link className="link" to="/approvals">Decide in Approvals ›</Link>}</span>
        </div>
      )}

      {app.renewal && (
        <div className="banner" style={{ background: '#e8f0fb' }}>
          <strong>Renewal of policy {app.renewal.policyNumber}, which ends {date(app.renewal.endsOn)}</strong>
          <span>This year: {ugx(app.renewal.lastPremiumUgx)} a year · sum insured {ugx(app.renewal.lastSumInsuredUgx)} · excess {ugx(app.renewal.lastExcessUgx)}.
            {app.renewal.wordingChanged ? ' The policy wording has a newer version.' : ''}</span>
          {app.renewal.servedTerms.length > 0 && <span>Waiting period served, so left out: {app.renewal.servedTerms.join(' · ')}</span>}
          <span>Quote early enough for the client to have the offer 30 days before cover ends. The answers carry over from last year.</span>
        </div>
      )}

      <div className="review">
        <div className="stack">
          <section className="panel-card">
            <h2>Applicant</h2>
            <dl className="facts">
              <div><dt>Name</dt><dd>{app.applicant?.name}</dd></div>
              <div><dt>Phone</dt><dd>{app.applicant?.phone} · confirmed by SMS</dd></div>
              {app.applicant?.nationalId && <div><dt>National ID</dt><dd>{app.applicant.nationalId}</dd></div>}
              {other.map((a) => <div key={a.key}><dt>{a.label}</dt><dd>{a.hidden ? <em className="muted">Hidden · health</em> : show(a.value)}</dd></div>)}
            </dl>
          </section>
          {material.length > 0 && (
            <section className="panel-card">
              <h2>Answers to material questions</h2>
              <table className="plain-table"><tbody>
                {material.map((a) => (
                  <tr key={a.key}><td>{a.label}</td><td><strong>{a.hidden ? <em className="muted">Hidden · health</em> : show(a.value)}</strong></td></tr>
                ))}
              </tbody></table>
            </section>
          )}
          {app.beneficiariesMode !== 'none' && (
            <section className="panel-card">
              <h2>Who receives the payout</h2>
              {app.beneficiaries.length === 0 ? <p className="muted">None named.</p> : (
                <table className="plain-table"><tbody>
                  {app.beneficiaries.map((b) => (
                    <tr key={b.id}><td>{b.firstName} {b.middleName ?? ''} {b.surname}</td><td>{b.relationship}</td><td>{b.phone ?? ''}</td><td className="right"><strong>{b.sharePercent}%</strong></td></tr>
                  ))}
                </tbody></table>
              )}
            </section>
          )}
          <section className="panel-card">
            <h2>Documents</h2>
            <div className="card-grid">
              {app.documents.map((d) => (
                <a key={d.id} className="doc-card" href={d.url} target="_blank" rel="noreferrer">
                  {d.contentType.startsWith('image/') ? <img src={d.url} alt={d.fieldKey ?? d.kind} /> : <span className="doc-pdf">PDF</span>}
                  <strong>{d.fieldKey?.replaceAll('_', ' ') ?? d.kind.replaceAll('_', ' ')}</strong>
                  <span className="small">{d.lat !== null ? `${d.lat.toFixed(4)}, ${d.lng?.toFixed(4)} · ${new Date(d.takenAt!).toLocaleString('en-GB')}` : date(d.createdAt)}{d.health ? ' · health' : ''}</span>
                </a>
              ))}
            </div>
            {app.hiddenDocuments > 0 && <p className="small">{app.hiddenDocuments} medical document{app.hiddenDocuments === 1 ? '' : 's'} hidden: health-data permission needed.</p>}
            <p className="small">Links last 15 minutes; reopen the page for fresh ones.</p>
          </section>
          {app.infoRequest && (
            <section className="panel-card">
              <h2>Information requested</h2>
              <p>{app.infoRequest.note}</p>
              <p className="small">Asked {date(app.infoRequest.requestedAt)} · due {date(app.infoRequest.dueAt)}</p>
              {app.infoRequest.repliedAt && <p><strong>Client replied {date(app.infoRequest.repliedAt)}:</strong> {app.infoRequest.reply ?? 'sent files'}</p>}
            </section>
          )}
          {app.quotes.length > 0 && (
            <section className="panel-card">
              <h2>Quotes</h2>
              {app.quotes.map((q) => (
                <div key={q.id} className="between">
                  <span>{ugx(q.premiumUgx)} a year · sum insured {ugx(q.sumInsuredUgx)} · excess {ugx(q.excessUgx)} · valid until {date(q.validUntil)}</span>
                  <Badge tone={q.status === 'issued' ? 'live' : 'draft'}>{q.status}</Badge>
                </div>
              ))}
            </section>
          )}
          <section className="panel-card">
            <h2>History</h2>
            <ul className="plain">
              {app.events.map((e, i) => <li key={i}>{date(e.at)} · {e.actor}: {e.from ? `${e.from.replaceAll('_', ' ')} → ` : ''}{e.to.replaceAll('_', ' ')}{e.note ? ` · “${e.note}”` : ''}</li>)}
            </ul>
          </section>
        </div>

        <aside className="stack">
          <section className="panel-card">
            <h2>Before applying</h2>
            <p className="note">{app.reading ? `Read ${app.reading.readPercent}% · understood ${app.reading.understood} of ${app.reading.checks}` : 'Read without an account; no score on record'}</p>
          </section>
          {app.canTake && <button className="primary" onClick={() => act('take', {}, 'Assigned to you')}>Take this application</button>}
          {app.canDecide && <Decision app={app} me={me} onQuote={(body) => act('quote', body, 'Quote sent. The client is told by SMS and in the app.')} />}
          {app.canRequestInfo && <button className="secondary" onClick={() => setModal('info')}>Request information</button>}
          {app.canDecide && app.status === 'submitted' && (
            <button className="link danger" onClick={() => setModal('decline')}>Decline with a reason</button>
          )}
          <p className="small">Your decision and the reason are saved in the audit log with your name.</p>
        </aside>
      </div>
      {modal === 'info' && <InfoModal onClose={() => setModal(null)} onSend={(b) => act('request-info', b, 'Request sent. The waiting clock is paused until the client replies.')} />}
      {modal === 'decline' && <DeclineModal onClose={() => setModal(null)} onSend={(b) => act('decline', b, 'Decline sent for review by a second underwriter.')} />}
    </div>
  )
}

function Decision({ app, onQuote }: { app: StaffApplication; me: StaffMe; onQuote: (body: unknown) => void }) {
  const last = app.quotes.find((q) => q.status === 'issued')
  const r = app.renewal
  const [premium, setPremium] = useState(last ? String(last.premiumUgx) : r ? String(r.lastPremiumUgx) : '')
  const [note, setNote] = useState(r?.note ?? '')
  const [sum, setSum] = useState(last ? String(last.sumInsuredUgx) : r ? String(r.lastSumInsuredUgx) : '')
  const [excess, setExcess] = useState(last ? String(last.excessUgx) : r ? String(r.lastExcessUgx) : '0')
  const [summary, setSummary] = useState(last?.insuredSummary ?? `${app.product} for ${app.applicant?.name ?? 'the applicant'}`)
  const [terms, setTerms] = useState<Record<string, string>>(() => Object.fromEntries(
    Object.keys(TERM_NAMES).map((k) => [k, (last?.terms[k] ?? r?.lastTerms[k]?.filter((t) => !r.servedTerms.includes(t)) ?? app.suggestedTerms[k] ?? []).join('\n')])))
  const [valid, setValid] = useState('30')
  const n = (s: string) => Number(s.replace(/[^\d]/g, ''))
  const lines = (s: string) => s.split('\n').map((x) => x.trim()).filter(Boolean)
  const yearly = n(premium)
  return (
    <section className="panel-card form">
      <h2>{last ? 'Change the quote' : 'Your decision'}</h2>
      <label>Premium (UGX a year)<input inputMode="numeric" value={premium} onChange={(e) => setPremium(e.target.value)} /></label>
      <div className="row2">
        <label>Sum insured (UGX)<input inputMode="numeric" value={sum} onChange={(e) => setSum(e.target.value)} /></label>
        <label>Excess per claim (UGX)<input inputMode="numeric" value={excess} onChange={(e) => setExcess(e.target.value)} /></label>
      </div>
      <label>What is insured<input value={summary} onChange={(e) => setSummary(e.target.value)} maxLength={500} /></label>
      {Object.entries(TERM_NAMES).map(([k, label]) => (
        <label key={k}>{label} <span className="small">one per line</span>
          <textarea rows={3} value={terms[k]} onChange={(e) => setTerms({ ...terms, [k]: e.target.value })} /></label>
      ))}
      {r ? (
        <>
          <label>Why the price or cover changed <span className="small">the client reads this</span>
            <textarea rows={3} value={note} onChange={(e) => setNote(e.target.value)} maxLength={500} /></label>
          <p className="small">Cover starts the day after the current policy ends. The offer stands until then.</p>
        </>
      ) : (
        <label>Valid for (days)<input inputMode="numeric" value={valid} onChange={(e) => setValid(e.target.value)} /></label>
      )}
      {yearly > 0 && (
        <p className="small">Client sees: {app.frequencyPreview.map((f) =>
          `${f.frequency.replace('_', '-')} ${ugx(Math.ceil(yearly * f.instalmentUgx / 100000))} × ${f.payments}`).join(' · ')}</p>
      )}
      <button className="primary" disabled={!yearly || !n(sum)} onClick={() => onQuote({
        premiumUgx: yearly, sumInsuredUgx: n(sum), excessUgx: n(excess), insuredSummary: summary,
        benefits: lines(terms.benefits), limits: lines(terms.limits), conditions: lines(terms.conditions), exclusions: lines(terms.exclusions),
        validDays: n(valid), renewalNote: r ? note : undefined,
      })}>{last ? 'Issue a new quote' : 'Issue quote'}</button>
      {last && <p className="small">The current quote stays on record; the new one replaces it for the client.</p>}
    </section>
  )
}

function InfoModal({ onClose, onSend }: { onClose: () => void; onSend: (b: unknown) => void }) {
  const [note, setNote] = useState('')
  const [days, setDays] = useState('7')
  return (
    <div className="modal-back" role="dialog" aria-modal="true" aria-label="Request information">
      <div className="modal">
        <h2>Request information</h2>
        <p className="muted">Say what is needed and why. The client sees this in the app and gets an SMS; your waiting clock pauses until they reply.</p>
        <label>What is needed, and why<textarea rows={4} value={note} onChange={(e) => setNote(e.target.value)} maxLength={1000} /></label>
        <label>Reply within (days)<input inputMode="numeric" value={days} onChange={(e) => setDays(e.target.value)} /></label>
        <div className="actions">
          <button className="secondary" onClick={onClose}>Cancel</button>
          <button className="primary" disabled={note.trim().length < 10} onClick={() => onSend({ note, dueDays: Number(days) })}>Send request</button>
        </div>
      </div>
    </div>
  )
}

function DeclineModal({ onClose, onSend }: { onClose: () => void; onSend: (b: unknown) => void }) {
  const [reason, setReason] = useState('')
  const [guideline, setGuideline] = useState('')
  const [reapply, setReapply] = useState('')
  return (
    <div className="modal-back" role="dialog" aria-modal="true" aria-label="Decline application">
      <div className="modal">
        <h2>Decline application</h2>
        <p className="muted">A second underwriter must agree before the client is told. Write the reason in plain words: the client reads it as you write it.</p>
        <label>Reason for the client<textarea rows={4} value={reason} onChange={(e) => setReason(e.target.value)} maxLength={1000} /></label>
        <label>Underwriting guideline it relies on<input value={guideline} onChange={(e) => setGuideline(e.target.value)} maxLength={300} /></label>
        <label>Can apply again from (optional)<input type="date" value={reapply} onChange={(e) => setReapply(e.target.value)} /></label>
        <div className="actions">
          <button className="secondary" onClick={onClose}>Cancel</button>
          <button className="primary" disabled={reason.trim().length < 20 || !guideline.trim()}
            onClick={() => onSend({ reason, guideline, reapplyAfter: reapply || null })}>Send for a second opinion</button>
        </div>
      </div>
    </div>
  )
}
