import { useState } from 'react'
import { api, ApiError, date } from '../api'
import type { AuditLine, AuditPage } from '../api'
import type { StaffMe } from '../auth'

/**
 * Audit log (FR-S-06): every action on client data, newest first, 50 at a time. Search by what was done, the kind of
 * record and the dates. It can only be read: the log is append-only, and "Check the chain" recomputes it to show
 * that no row was changed. Only the compliance officer and administrators open it, as the details hold reasons.
 */
export function Audit({ me }: { me: StaffMe }) {
  const [action, setAction] = useState('')
  const [entity, setEntity] = useState('')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [lines, setLines] = useState<AuditLine[] | null>(null)
  const [next, setNext] = useState<number | null>(null)
  const [chain, setChain] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const allowed = me.role === 'compliance_officer' || me.role === 'administrator'
  if (!allowed) return <div className="stack"><h1>Audit log</h1><p className="muted">The audit log is read by the compliance officer and administrators.</p></div>

  function run(before?: number) {
    const q = new URLSearchParams()
    if (action) q.set('action', action)
    if (entity) q.set('entity', entity)
    if (from) q.set('from', from)
    if (to) q.set('to', to)
    if (before) q.set('before', String(before))
    setError(null)
    api<AuditPage>('GET', `/staff/audit?${q}`).then((p) => { setLines(before ? [...(lines ?? []), ...p.lines] : p.lines); setNext(p.next) })
      .catch((e: ApiError) => setError(e.message))
  }

  function verify() {
    setChain(null)
    api<{ intact: boolean }>('POST', '/staff/audit/verify').then((c) => setChain(c.intact ? 'The chain is intact: no row has been changed.' : 'A row of the chain does not match. Tell your administrator now.'))
      .catch((e: ApiError) => setError(e.message))
  }

  return (
    <div className="stack">
      <header className="page-head"><div><h1>Audit log</h1><p className="muted">Newest first. It can be read but never changed.</p></div>
        <button className="link" onClick={verify}>Check the chain</button></header>
      {chain && <p className="note" role="status">{chain}</p>}
      {error && <p className="error" role="alert">{error}</p>}
      <form className="row" onSubmit={(e) => { e.preventDefault(); run() }}>
        <input aria-label="Action" placeholder="Action, e.g. claim_approved" value={action} onChange={(e) => setAction(e.target.value)} />
        <input aria-label="Kind of record" placeholder="Record, e.g. claims" value={entity} onChange={(e) => setEntity(e.target.value)} />
        <input aria-label="From" type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
        <input aria-label="To" type="date" value={to} onChange={(e) => setTo(e.target.value)} />
        <button className="primary">Search</button>
      </form>
      {lines && (lines.length === 0 ? <p className="muted">Nothing found.</p> : (
        <table className="table"><thead><tr><th>When</th><th>Who</th><th>What</th><th>Record</th><th>Details</th></tr></thead>
          <tbody>{lines.map((l) => (
            <tr key={l.seq}><td>{date(l.at)} {new Date(l.at).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })}</td>
              <td>{l.actor}{l.role && <span className="sub">{l.role.replace('_', ' ')}</span>}</td>
              <td>{l.action}</td><td>{l.entity}</td>
              <td className="small">{Object.entries(l.details).map(([k, v]) => `${k}: ${String(v)}`).join(' · ')}</td></tr>
          ))}</tbody></table>
      ))}
      {next && <p><button className="link" onClick={() => run(next)}>Older ›</button></p>}
    </div>
  )
}
