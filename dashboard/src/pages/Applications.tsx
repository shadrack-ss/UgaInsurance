import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { api, ApiError, stageTone, waited } from '../api'
import type { QueueRow } from '../api'
import type { StaffMe } from '../auth'
import { Badge } from '../components/Layout'

type View = 'open' | 'mine' | 'new' | 'info' | 'quoted' | 'declined'
const VIEWS: [View, string][] = [['open', 'All open'], ['mine', 'Assigned to me'], ['new', 'New'], ['info', 'Waiting for the client'],
  ['quoted', 'Quote issued'], ['declined', 'Declined in 30 days']]

/** Figma 21 · Applications: proposals waiting for an underwriter, oldest first (FR-S-01). */
export function Applications({ me }: { me: StaffMe }) {
  const [view, setView] = useState<View>('open')
  const [rows, setRows] = useState<QueueRow[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const underwriter = me.role === 'underwriter'

  useEffect(() => {
    if (!underwriter) return
    api<QueueRow[]>('GET', `/staff/applications?view=${view}`).then(setRows).catch((e: ApiError) => setError(e.message))
  }, [view, underwriter])

  if (!underwriter) {
    return <div className="stack"><h1>Applications</h1><p className="muted">Applications are reviewed by underwriters.</p></div>
  }
  return (
    <div className="stack">
      <header className="page-head">
        <div><h1>Applications</h1><p className="muted">Proposals waiting for an underwriter, oldest first</p></div>
      </header>
      <div className="tabs" role="tablist">
        {VIEWS.map(([v, label]) => (
          <button key={v} role="tab" aria-selected={view === v} className={view === v ? 'tab on' : 'tab'} onClick={() => setView(v)}>{label}</button>
        ))}
      </div>
      {error && <p className="error" role="alert">{error}</p>}
      <table className="table">
        <thead><tr><th>Application</th><th>Client</th><th>Product</th><th>Read / understood</th><th>Stage</th><th>Waiting</th><th>Assigned</th><th /></tr></thead>
        <tbody>
          {rows?.map((r) => (
            <tr key={r.id}>
              <td><strong>{r.number}</strong>{r.health && <span className="sub">{r.healthHidden ? 'Health answers · hidden from you' : 'Health answers'}</span>}</td>
              <td>{r.client}</td>
              <td>{r.product}</td>
              <td>{r.reading ? `${r.reading.readPercent}% · ${r.reading.understood} of ${r.reading.checks}` : '—'}</td>
              <td><Badge tone={stageTone(r.status)}>{r.stage}</Badge></td>
              <td>{r.status === 'declined' ? 'Closed' : r.clockPaused ? `${waited(r.waitingSeconds)} · paused` : waited(r.waitingSeconds)}</td>
              <td>{r.mine ? 'You' : r.assignedTo ?? <span className="muted">Nobody yet</span>}</td>
              <td className="right"><Link className="link" to={`/applications/${r.id}`}>{r.mine && r.status === 'submitted' ? 'Review ›' : 'Open ›'}</Link></td>
            </tr>
          ))}
          {rows && rows.length === 0 && <tr><td colSpan={8} className="muted">Nothing here.</td></tr>}
        </tbody>
      </table>
      <p className="note">Read / understood shows how much of the product the client read and how many checks they got right first time, before applying. The waiting time leaves out time spent waiting for the client.</p>
    </div>
  )
}
