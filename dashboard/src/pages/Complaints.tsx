import { useEffect, useState } from 'react'
import { api, ApiError, date } from '../api'
import type { ComplaintDetail, ComplaintRow } from '../api'
import type { StaffMe } from '../auth'
import { Badge } from '../components/Layout'

const ALLOWED = ['compliance_officer', 'claims_manager', 'administrator']
type View = 'open' | 'answered' | 'all'
const VIEWS: [View, string][] = [['open', 'Open'], ['answered', 'Answered'], ['all', 'All']]

/**
 * Complaints (FR-S-14): the queue with the reply-by date of each, soonest first. A complaint past its date is
 * marked overdue. The reply is written here and the client reads it in the app; one nobody can settle goes to
 * the principal officer.
 */
export function Complaints({ me }: { me: StaffMe }) {
  const [view, setView] = useState<View>('open')
  const [rows, setRows] = useState<ComplaintRow[] | null>(null)
  const [one, setOne] = useState<ComplaintDetail | null>(null)
  const [text, setText] = useState('')
  const [to, setTo] = useState('')
  const [error, setError] = useState<string | null>(null)
  const allowed = ALLOWED.includes(me.role)
  const fail = (e: ApiError) => setError(e.message)

  const load = () => api<ComplaintRow[]>('GET', `/staff/complaints?view=${view}`).then(setRows).catch(fail)
  useEffect(() => { if (allowed) load() }, [view, allowed]) // eslint-disable-line react-hooks/exhaustive-deps

  function act(path: string, body?: unknown) {
    if (!one) return
    setError(null)
    api<ComplaintDetail>('POST', `/staff/complaints/${one.id}/${path}`, body).then((d) => { setOne(d); setText(''); setTo(''); load() }).catch(fail)
  }

  if (!allowed) return <div className="stack"><h1>Complaints</h1><p className="muted">Complaints are handled by the compliance officer, claims managers and administrators.</p></div>

  if (one) {
    return (
      <div className="stack">
        <header className="page-head">
          <div><h1>{one.ref}</h1><p className="muted">{one.clientName}{one.clientPhone ? ` · ${one.clientPhone}` : ''} · made {date(one.createdAt)}</p></div>
          <button className="link" onClick={() => setOne(null)}>‹ Back to the queue</button>
        </header>
        {error && <p className="error" role="alert">{error}</p>}
        <p><Badge tone={one.overdue ? 'back' : one.status === 'answered' || one.status === 'closed' ? 'live' : 'waiting'}>{one.status}</Badge>{' '}
          Reply by <strong>{date(one.replyBy)}</strong>{one.overdue && ' — past its date'}{one.dueSoon && ' — due soon'}</p>
        <section className="panel-card"><h3>What the client wrote</h3><p>{one.body}</p></section>
        {one.escalatedTo && <p className="note">Escalated to {one.escalatedTo} on {date(one.escalatedAt!)}.</p>}
        {one.response && <section className="panel-card"><h3>The reply</h3><p>{one.response}</p>
          <p className="muted">{one.handledBy} · {one.respondedAt ? date(one.respondedAt) : ''}</p></section>}
        {one.canRespond && (
          <section className="panel-card">
            <label>Reply the client will read
              <textarea rows={5} value={text} onChange={(e) => setText(e.target.value)} maxLength={2000} /></label>
            <p><button className="primary" disabled={text.trim().length < 20} onClick={() => act('respond', { response: text })}>Send the reply</button></p>
          </section>
        )}
        {one.canEscalate && (
          <section className="panel-card">
            <label>Escalate to (the principal officer)
              <input value={to} onChange={(e) => setTo(e.target.value)} maxLength={120} /></label>
            <p><button className="link" disabled={to.trim().length < 3} onClick={() => act('escalate', { to })}>Escalate</button></p>
          </section>
        )}
        {one.canClose && <p><button className="primary" onClick={() => act('close')}>Close the complaint</button></p>}
      </div>
    )
  }

  return (
    <div className="stack">
      <header className="page-head"><div><h1>Complaints</h1><p className="muted">Soonest reply-by date first</p></div></header>
      <div className="tabs" role="tablist">
        {VIEWS.map(([v, label]) => <button key={v} role="tab" aria-selected={view === v} className={view === v ? 'tab on' : 'tab'} onClick={() => setView(v)}>{label}</button>)}
      </div>
      {error && <p className="error" role="alert">{error}</p>}
      {rows && (rows.length === 0 ? <p className="muted">Nothing here.</p> : (
        <table className="table"><thead><tr><th>Complaint</th><th>Status</th><th>Reply by</th><th>Handled by</th><th /></tr></thead>
          <tbody>{rows.map((r) => (
            <tr key={r.id}><td>{r.ref} · {r.clientName}<span className="sub">{r.preview}</span></td>
              <td>{r.status}</td>
              <td>{date(r.replyBy)}{r.overdue && <span className="sub">Past its date</span>}{r.dueSoon && <span className="sub">Due soon</span>}</td>
              <td>{r.handledBy ?? <span className="muted">Nobody yet</span>}</td>
              <td className="right"><button className="link" onClick={() => { setError(null); api<ComplaintDetail>('GET', `/staff/complaints/${r.id}`).then(setOne).catch(fail) }}>Open ›</button></td></tr>
          ))}</tbody></table>
      ))}
    </div>
  )
}
