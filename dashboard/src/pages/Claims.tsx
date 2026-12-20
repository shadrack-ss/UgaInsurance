import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { api, ApiError, claimTone, date, ugx, waited } from '../api'
import type { ClaimQueueRow } from '../api'
import type { StaffMe } from '../auth'
import { Badge } from '../components/Layout'

type View = 'open' | 'mine' | 'new' | 'docs' | 'decline' | 'decided'
const VIEWS: [View, string][] = [['open', 'All open'], ['mine', 'Assigned to me'], ['new', 'New'], ['docs', 'Waiting for the client'],
  ['decline', 'Decline awaiting approval'], ['decided', 'Decided in 30 days']]

/** Figma 70 · Claims: reported claims waiting for an officer, oldest first (FR-S-02). */
export function Claims({ me }: { me: StaffMe }) {
  const [view, setView] = useState<View>('open')
  const [rows, setRows] = useState<ClaimQueueRow[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const allowed = me.role === 'claims_officer' || me.role === 'claims_manager'

  useEffect(() => {
    if (!allowed) return
    api<ClaimQueueRow[]>('GET', `/staff/claims?view=${view}`).then(setRows).catch((e: ApiError) => setError(e.message))
  }, [view, allowed])

  if (!allowed) return <div className="stack"><h1>Claims</h1><p className="muted">Claims are handled by claims officers and claims managers.</p></div>
  return (
    <div className="stack">
      <header className="page-head">
        <div><h1>Claims</h1><p className="muted">Reported claims, oldest first</p></div>
      </header>
      <div className="tabs" role="tablist">
        {VIEWS.map(([v, label]) => (
          <button key={v} role="tab" aria-selected={view === v} className={view === v ? 'tab on' : 'tab'} onClick={() => setView(v)}>{label}</button>
        ))}
      </div>
      {error && <p className="error" role="alert">{error}</p>}
      <table className="table">
        <thead><tr><th>Claim</th><th>Client</th><th>Cover</th><th>Stage</th><th>Waiting</th><th>Claimed</th><th>Assigned</th><th /></tr></thead>
        <tbody>
          {rows?.map((r) => (
            <tr key={r.id}>
              <td><strong>{r.claimNo}</strong>
                <span className="sub">{r.typeLabel}{r.late ? ' · reported late' : ''}{r.health ? (r.healthHidden ? ' · health details hidden from you' : ' · health details') : ''}</span></td>
              <td>{r.clientName}</td>
              <td>{r.productTitle}</td>
              <td><Badge tone={claimTone(r.status)}>{r.stage}</Badge>{r.overdue && <span className="sub">Past its target {date(r.targetDueAt)}</span>}</td>
              <td>{r.docsRequested ? `${waited(r.waitingSeconds)} · paused` : waited(r.waitingSeconds)}</td>
              <td>{r.amountClaimedUgx != null ? ugx(r.amountClaimedUgx) : '—'}</td>
              <td>{r.mine ? 'You' : r.assignedTo ?? <span className="muted">Nobody yet</span>}</td>
              <td className="right"><Link className="link" to={`/claims/${r.id}`}>{r.mine ? 'Assess ›' : 'Open ›'}</Link></td>
            </tr>
          ))}
          {rows && rows.length === 0 && <tr><td colSpan={8} className="muted">Nothing here.</td></tr>}
        </tbody>
      </table>
      <p className="note">The waiting time leaves out time spent waiting for the client. A claim with health details can be opened and decided only by an officer with the health-data permission.</p>
    </div>
  )
}
