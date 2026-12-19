import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { ago, api, ApiError, date, ROLE } from '../api'
import type { ApprovalRow, Version } from '../api'
import type { StaffMe } from '../auth'
import { Badge } from '../components/Layout'

type Tab = 'waiting' | 'mine' | 'decided'

/** Figma 101 · Approvals. Content waiting for compliance is listed with the second-person requests. */
export function Approvals({ me }: { me: StaffMe }) {
  const [tab, setTab] = useState<Tab>('waiting')
  const [rows, setRows] = useState<ApprovalRow[]>([])
  const [content, setContent] = useState<Version[]>([])
  const [deciding, setDeciding] = useState<ApprovalRow | null>(null)
  const [error, setError] = useState<string | null>(null)
  const compliance = me.role === 'compliance_officer'

  const load = (t: Tab) => {
    api<ApprovalRow[]>('GET', `/staff/approvals?view=${t}`).then(setRows).catch((e: ApiError) => setError(e.message))
    if (compliance && t === 'waiting') api<Version[]>('GET', '/staff/versions?status=in_review').then(setContent).catch(() => setContent([]))
    else Promise.resolve([] as Version[]).then(setContent)
  }
  useEffect(() => { load(tab) }, [tab]) // eslint-disable-line react-hooks/exhaustive-deps

  const waitingCount = tab === 'waiting' ? rows.length + content.length : null
  return (
    <div className="stack">
      <header className="page-head">
        <div><h1>Approvals</h1><p className="muted">Actions another person asked to make · you cannot approve your own requests</p></div>
      </header>
      <div className="tabs" role="tablist">
        {(['waiting', 'mine', 'decided'] as Tab[]).map((t) => (
          <button key={t} role="tab" aria-selected={tab === t} className={tab === t ? 'tab on' : 'tab'} onClick={() => setTab(t)}>
            {t === 'waiting' ? `Waiting for me${waitingCount !== null ? ` (${waitingCount})` : ''}` : t === 'mine' ? 'I asked' : 'Decided in the last 30 days'}
          </button>
        ))}
      </div>
      {error && <p className="error" role="alert">{error}</p>}
      <table className="table">
        <thead><tr><th>Request</th><th>Asked by</th><th>{tab === 'decided' ? 'Decision' : 'Why it needs a second person'}</th>
          <th>{tab === 'decided' ? 'When' : 'Waiting'}</th><th /></tr></thead>
        <tbody>
          {content.map((v) => (
            <tr key={v.id}>
              <td><strong>Publish {v.productName}, draft version {v.versionNo}</strong>
                <span className="sub">{v.cards.length} cards · {v.checks} checks · {v.flags.filter((f) => f.status === 'open').length} open flags</span></td>
              <td><strong>{v.submittedBy?.name}</strong><span className="sub">{ROLE(v.submittedBy?.role ?? '')}</span></td>
              <td>Changes what clients read and sign</td>
              <td>{ago(v.submittedAt)}</td>
              <td className="right"><Link className="link" to={`/content/versions/${v.id}`}>Review ›</Link></td>
            </tr>
          ))}
          {rows.map((r) => (
            <tr key={r.id}>
              <td><strong>{r.title}</strong>{r.detail && <span className="sub">{r.detail}</span>}
                {r.title !== r.reason && <span className="sub">“{r.reason}”</span>}</td>
              <td><strong>{r.askedBy?.name}</strong><span className="sub">{ROLE(r.askedBy?.role ?? '')}</span></td>
              <td>{tab === 'decided'
                ? <><Badge tone={r.status === 'approved' ? 'live' : 'back'}>{r.status === 'approved' ? 'Approved' : 'Sent back'}</Badge>
                  <span className="sub">{r.decidedBy?.name}{r.decisionReason ? ` · “${r.decisionReason}”` : ''}</span></>
                : r.why}</td>
              <td>{tab === 'decided' ? date(r.decidedAt) : ago(r.requestedAt)}</td>
              <td className="right">{tab === 'waiting' && <button className="link" onClick={() => setDeciding(r)}>Review ›</button>}</td>
            </tr>
          ))}
          {rows.length + content.length === 0 && <tr><td colSpan={5} className="muted">Nothing here.</td></tr>}
        </tbody>
      </table>
      <p className="note">Declines of claims and applications go to a second claims officer or underwriter, and big claim payouts to a manager. They see those requests here, on their own list.</p>
      {deciding && <Decide row={deciding} onClose={() => setDeciding(null)} onDone={() => { setDeciding(null); load(tab) }} />}
    </div>
  )
}

function Decide({ row, onClose, onDone }: { row: ApprovalRow; onClose: () => void; onDone: () => void }) {
  const [reason, setReason] = useState('')
  const [error, setError] = useState<string | null>(null)
  async function decide(kind: 'approve' | 'reject') {
    try {
      await api('POST', `/staff/approvals/${row.id}/${kind}`, { reason })
      onDone()
    } catch (e) {
      setError((e as ApiError).message)
    }
  }
  return (
    <div className="modal-back" role="dialog" aria-modal="true" aria-labelledby="decide-title">
      <div className="modal">
        <h2 id="decide-title">{row.title}</h2>
        {row.detail && <p><strong>What changes:</strong> {row.detail}</p>}
        <p className="muted">Asked by {row.askedBy?.name}: “{row.reason}”</p>
        <label>Your reason (needed to refuse)<textarea value={reason} onChange={(e) => setReason(e.target.value)} rows={3} /></label>
        {error && <p className="error" role="alert">{error}</p>}
        <div className="actions">
          <button className="secondary" onClick={onClose}>Cancel</button>
          <button className="secondary" onClick={() => decide('reject')}>Send back</button>
          <button className="primary" onClick={() => decide('approve')}>Approve</button>
        </div>
      </div>
    </div>
  )
}
