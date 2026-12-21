import { useEffect, useState } from 'react'
import { api, ApiError, date, TYPE_LABEL } from '../api'
import type { DataRequestDetail, DataRequestRow } from '../api'
import type { StaffMe } from '../auth'

type View = 'open' | 'done' | 'all'
const VIEWS: [View, string][] = [['open', 'Open'], ['done', 'Done'], ['all', 'All']]
type Officer = { id: string; name: string; role: string }

/**
 * Data requests (FR-S-13): copy, correction and deletion, with the due date of each. The compliance officer
 * checks who is asking first; nothing else is possible before that. A copy is compiled by the system and sent
 * to the client by SMS, so it never appears here. A correction about health goes to an officer who holds the
 * health-data permission, and only that officer can finish it. Someone with that permission sees just the
 * requests routed to them.
 */
export function DataRequests({ me }: { me: StaffMe }) {
  const handler = me.role === 'compliance_officer' || me.role === 'administrator'
  const [view, setView] = useState<View>('open')
  const [rows, setRows] = useState<DataRequestRow[] | null>(null)
  const [one, setOne] = useState<DataRequestDetail | null>(null)
  const [officers, setOfficers] = useState<Officer[]>([])
  const [pick, setPick] = useState('')
  const [note, setNote] = useState('')
  const [reason, setReason] = useState('')
  const [first, setFirst] = useState('')
  const [surname, setSurname] = useState('')
  const [error, setError] = useState<string | null>(null)
  const fail = (e: ApiError) => setError(e.message)

  const load = () => api<DataRequestRow[]>('GET', `/staff/data-requests?view=${view}`).then(setRows).catch(fail)
  useEffect(() => { load() }, [view]) // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { if (handler) api<Officer[]>('GET', '/staff/data-requests/health-officers').then(setOfficers).catch(() => setOfficers([])) }, [handler])

  function act(path: string, body?: unknown) {
    if (!one) return
    setError(null)
    api<DataRequestDetail>('POST', `/staff/data-requests/${one.id}/${path}`, body).then((d) => { setOne(d); setNote(''); setReason(''); load() }).catch(fail)
  }

  if (one) {
    return (
      <div className="stack">
        <header className="page-head">
          <div><h1>{one.ref} · {TYPE_LABEL[one.type]}</h1><p className="muted">{one.clientName} · made {date(one.createdAt)} · due {date(one.dueAt)}
            {one.overdue && ' · past its date'}{one.dueSoon && ' · due soon'}</p></div>
          <button className="link" onClick={() => setOne(null)}>‹ Back to the queue</button>
        </header>
        {error && <p className="error" role="alert">{error}</p>}
        <dl className="facts">
          <dt>Status</dt><dd>{one.status.replace('_', ' ')}</dd>
          <dt>Who is asking</dt><dd>{one.identityChecked ? 'Checked' : 'Not checked yet'}</dd>
          {one.health && <><dt>About</dt><dd>Health information{one.routedTo ? ` · with ${one.routedTo}` : ''}</dd></>}
          {one.details !== null && <><dt>What they wrote</dt><dd>{one.details}</dd></>}
          {one.detailsHidden && <><dt>What they wrote</dt><dd className="muted">Health details are hidden from you. Route it to an officer who may see them.</dd></>}
        </dl>
        {one.letter && <section className="panel-card"><h3>The letter the client read</h3><p>{one.letter}</p></section>}
        {one.canVerify && (
          <section className="panel-card"><p>Check who is asking (for example by calling the phone number on record) before anything is done.</p>
            <button className="primary" onClick={() => act('verify-identity')}>I have checked who is asking</button></section>
        )}
        {one.canCorrectProfile && (
          <section className="panel-card"><h3>Correct their name</h3>
            <div className="row"><input aria-label="First name" placeholder="First name" value={first} onChange={(e) => setFirst(e.target.value)} />
              <input aria-label="Surname" placeholder="Surname" value={surname} onChange={(e) => setSurname(e.target.value)} />
              <button className="link" disabled={!first && !surname} onClick={() => act('correct-profile', { firstName: first, surname })}>Save</button></div></section>
        )}
        {one.canRoute && !one.routedTo && (
          <section className="panel-card"><h3>Send to an officer who may see health answers</h3>
            <select aria-label="Officer" value={pick} onChange={(e) => setPick(e.target.value)}>
              <option value="">Choose…</option>{officers.map((o) => <option key={o.id} value={o.id}>{o.name}</option>)}</select>{' '}
            <button className="primary" disabled={!pick} onClick={() => act('route', { staffId: pick })}>Send</button></section>
        )}
        {one.canComplete && (
          <section className="panel-card">
            <label>Add a line to the letter (optional)
              <textarea rows={2} value={note} onChange={(e) => setNote(e.target.value)} maxLength={1000} /></label>
            <p><button className="primary" onClick={() => act('complete', { note })}>
              {one.type === 'copy' ? 'Compile the copy and send the link' : one.type === 'deletion' ? 'Delete what can be deleted and send the letter' : 'Mark done and send the letter'}</button></p>
          </section>
        )}
        {handler && one.identityChecked && ['received', 'in_progress'].includes(one.status) && (
          <section className="panel-card"><label>Or refuse it, and say why in plain words
            <textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} maxLength={1000} /></label>
            <p><button className="link" disabled={reason.trim().length < 20} onClick={() => act('reject', { reason })}>Refuse the request</button></p></section>
        )}
        {handler && one.type === 'copy' && one.copyReady && <p><button className="link" onClick={() => act('resend-link')}>Send a new link by SMS</button></p>}
      </div>
    )
  }

  return (
    <div className="stack">
      <header className="page-head"><div><h1>Data requests</h1><p className="muted">{handler ? 'Copy, correction and deletion, soonest due first' : 'Health corrections routed to you'}</p></div></header>
      {handler && <div className="tabs" role="tablist">
        {VIEWS.map(([v, label]) => <button key={v} role="tab" aria-selected={view === v} className={view === v ? 'tab on' : 'tab'} onClick={() => setView(v)}>{label}</button>)}
      </div>}
      {error && <p className="error" role="alert">{error}</p>}
      {rows && (rows.length === 0 ? <p className="muted">Nothing here.</p> : (
        <table className="table"><thead><tr><th>Request</th><th>Status</th><th>Due</th><th /></tr></thead>
          <tbody>{rows.map((r) => (
            <tr key={r.id}><td>{r.ref} · {TYPE_LABEL[r.type]}<span className="sub">{r.clientName}{r.health ? ' · health' : ''}</span></td>
              <td>{r.status.replace('_', ' ')}{!r.identityChecked && ' · identity not checked'}</td>
              <td>{date(r.dueAt)}{r.overdue && <span className="sub">Past its date</span>}{r.dueSoon && <span className="sub">Due soon</span>}</td>
              <td className="right"><button className="link" onClick={() => { setError(null); api<DataRequestDetail>('GET', `/staff/data-requests/${r.id}`).then(setOne).catch(fail) }}>Open ›</button></td></tr>
          ))}</tbody></table>
      ))}
    </div>
  )
}
