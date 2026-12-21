import { useState } from 'react'
import { Link } from 'react-router'
import { api, ApiError, claimTone, date, ugx } from '../api'
import type { ClientFound, ClientRecord } from '../api'
import type { StaffMe } from '../auth'
import { Badge } from '../components/Layout'

/** Roles that may look people up; the content editor writes cards and has no reason to (FR-S-12). */
const ALLOWED = ['underwriter', 'claims_officer', 'claims_manager', 'compliance_officer', 'finance_officer', 'administrator']

/**
 * Clients (FR-S-12): search by name or phone; the phone stays masked in the list. Opening a record asks for a
 * reason, which the server logs before it returns anything. The whole National ID asks for a second reason.
 * A reason is a sentence about the work in hand ("client phoned about claim 41"), not a formality.
 */
export function Clients({ me }: { me: StaffMe }) {
  const [q, setQ] = useState('')
  const [found, setFound] = useState<ClientFound[] | null>(null)
  const [asking, setAsking] = useState<ClientFound | null>(null)
  const [reason, setReason] = useState('')
  const [record, setRecord] = useState<ClientRecord | null>(null)
  const [fullId, setFullId] = useState<string | null>(null)
  const [askingId, setAskingId] = useState(false)
  const [idReason, setIdReason] = useState('')
  const [error, setError] = useState<string | null>(null)

  if (!ALLOWED.includes(me.role)) return <div className="stack"><h1>Clients</h1><p className="muted">Your role does not look up clients.</p></div>

  const fail = (e: ApiError) => setError(e.message)

  function search(e: React.FormEvent) {
    e.preventDefault()
    setError(null)
    api<ClientFound[]>('GET', `/staff/clients?q=${encodeURIComponent(q)}`).then(setFound).catch(fail)
  }

  function open() {
    if (!asking) return
    setError(null)
    api<ClientRecord>('POST', `/staff/clients/${asking.id}/open`, { reason }).then((r) => {
      setRecord(r); setAsking(null); setReason(''); setFullId(null)
    }).catch(fail)
  }

  function showId() {
    if (!record) return
    setError(null)
    api<{ nationalId: string }>('POST', `/staff/clients/${record.id}/full-id`, { reason: idReason })
      .then((r) => { setFullId(r.nationalId); setAskingId(false); setIdReason('') }).catch(fail)
  }

  if (record) {
    return (
      <div className="stack">
        <header className="page-head">
          <div><h1>{record.name}</h1><p className="muted">Registered {date(record.registeredAt)} · {record.status}</p></div>
          <button className="link" onClick={() => { setRecord(null); setFullId(null) }}>‹ Back to the list</button>
        </header>
        {error && <p className="error" role="alert">{error}</p>}
        <dl className="facts">
          <dt>Phone</dt><dd>{record.phone}</dd>
          <dt>Language</dt><dd>{record.language}</dd>
          <dt>National ID</dt>
          <dd>
            {!record.hasNationalId ? 'None kept' : fullId ?? record.maskedNationalId}
            {record.hasNationalId && !fullId && !askingId && <> · <button className="link" onClick={() => setAskingId(true)}>Show the whole number</button></>}
          </dd>
        </dl>
        {askingId && (
          <section className="panel-card">
            <label>Why do you need the whole number? This is logged.
              <textarea rows={2} value={idReason} onChange={(e) => setIdReason(e.target.value)} maxLength={300} /></label>
            <p><button className="primary" disabled={idReason.trim().length < 10} onClick={showId}>Show</button>{' '}
              <button className="link" onClick={() => setAskingId(false)}>Cancel</button></p>
          </section>
        )}
        <section className="panel-card">
          <h3>Policies</h3>
          {record.policies.length === 0 ? <p className="muted">None.</p> : (
            <table className="table"><thead><tr><th>Policy</th><th>Product</th><th>Status</th><th className="right">Sum insured</th></tr></thead>
              <tbody>{record.policies.map((p) => (
                <tr key={p.id}><td>{p.number}</td><td>{p.productTitle}</td><td>{p.status.replace('_', ' ')}</td><td className="right">{ugx(p.sumInsuredUgx)}</td></tr>
              ))}</tbody></table>
          )}
        </section>
        <section className="panel-card">
          <h3>Claims</h3>
          {record.claims.length === 0 ? <p className="muted">None.</p> : (
            <table className="table"><thead><tr><th>Claim</th><th>Type</th><th>Stage</th><th /></tr></thead>
              <tbody>{record.claims.map((c) => (
                <tr key={c.id}><td>{c.claimNo}</td><td>{c.typeLabel}</td><td><Badge tone={claimTone(c.status)}>{c.stage}</Badge></td>
                  <td className="right">{c.healthHidden ? <span className="muted">Health details hidden from you</span> : <Link className="link" to={`/claims/${c.id}`}>Open ›</Link>}</td></tr>
              ))}</tbody></table>
          )}
        </section>
        <section className="panel-card">
          <h3>Who has opened this record</h3>
          <table className="table"><thead><tr><th>Who</th><th>Why</th><th>When</th></tr></thead>
            <tbody>{record.recentViews.map((v, i) => (
              <tr key={i}><td>{v.staffName}</td><td>{v.reason}{v.fullIdShown && <span className="sub">Whole National ID shown</span>}</td>
                <td>{date(v.at)} {new Date(v.at).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })}</td></tr>
            ))}</tbody></table>
        </section>
      </div>
    )
  }

  return (
    <div className="stack">
      <header className="page-head"><div><h1>Clients</h1><p className="muted">Find a client by name or phone. Opening a record asks for a reason, which is logged.</p></div></header>
      <form onSubmit={search} className="row">
        <input aria-label="Name or phone" value={q} onChange={(e) => setQ(e.target.value)} placeholder="Name or phone number" />
        <button className="primary" disabled={q.trim().length < 2}>Search</button>
      </form>
      {error && <p className="error" role="alert">{error}</p>}
      {found && (found.length === 0 ? <p className="muted">Nobody found.</p> : (
        <table className="table"><thead><tr><th>Name</th><th>Phone</th><th>Status</th><th /></tr></thead>
          <tbody>{found.map((c) => (
            <tr key={c.id}><td>{c.name}</td><td>{c.maskedPhone}</td><td>{c.status}</td>
              <td className="right"><button className="link" onClick={() => { setAsking(c); setReason('') }}>Open ›</button></td></tr>
          ))}</tbody></table>
      ))}
      {asking && (
        <section className="panel-card" role="dialog" aria-label={`Open ${asking.name}`}>
          <h3>Open {asking.name}</h3>
          <label>Why do you need this record? This is logged with your name.
            <textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} maxLength={300} /></label>
          <p><button className="primary" disabled={reason.trim().length < 10} onClick={open}>Open the record</button>{' '}
            <button className="link" onClick={() => setAsking(null)}>Cancel</button></p>
        </section>
      )}
    </div>
  )
}
