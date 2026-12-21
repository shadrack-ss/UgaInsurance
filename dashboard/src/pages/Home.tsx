import { useEffect, useState } from 'react'
import type { StaffMe } from '../auth'
import { Link } from 'react-router'
import { api, type ApiError, type ClaimQueueRow, type ComplaintRow, type DataRequestRow, date, type QueueRow, ROLE, TYPE_LABEL, waited } from '../api'

type Refusal = { reason: string; account: string; provider: string; at: string }

type Behind = { id: string; number: string; productTitle: string; client: string; status: string; graceUntil: string | null; pausedAt: string | null; cancelRequested: boolean }

/** The most rows shown per list; the full queues are one click away. */
const SHOWN = 8

/**
 * The waiting board (FR-S-03): what is waiting for this person, longest first, with the time it has waited.
 * It is built from the queues each page already uses, so a row here is never different from the same row
 * there, and a person sees only the lists their role may open. Time waited leaves out time spent waiting
 * for the client. Administrators also see refused sign-ins (SDD 5.2.1 iv).
 */
export function Home({ me }: { me: StaffMe }) {
  const [refused, setRefused] = useState<Refusal[] | null>(null)
  const [apps, setApps] = useState<QueueRow[] | null>(null)
  const [claims, setClaims] = useState<ClaimQueueRow[] | null>(null)
  const [behind, setBehind] = useState<Behind[] | null>(null)
  const [complaints, setComplaints] = useState<ComplaintRow[] | null>(null)
  const [requests, setRequests] = useState<DataRequestRow[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  useEffect(() => {
    const fail = (e: ApiError) => setError(e.message)
    if (me.role === 'underwriter') api<QueueRow[]>('GET', '/staff/applications?view=open').then(setApps).catch(fail)
    if (me.role === 'claims_officer' || me.role === 'claims_manager') api<ClaimQueueRow[]>('GET', '/staff/claims?view=open').then(setClaims).catch(fail)
    if (me.role === 'compliance_officer' || me.role === 'administrator') {
      api<ComplaintRow[]>('GET', '/staff/complaints?view=open').then(setComplaints).catch(fail)
      api<DataRequestRow[]>('GET', '/staff/data-requests?view=open').then(setRequests).catch(fail)
    }
    if (me.role === 'finance_officer' || me.role === 'administrator') api<Behind[]>('GET', '/staff/policies/behind').then(setBehind).catch(fail)
  }, [me.role])
  useEffect(() => {
    if (me.role === 'administrator') api<Refusal[]>('GET', '/staff/security/refused-sign-ins?days=7').then(setRefused).catch(() => setRefused([]))
  }, [me.role])
  return (
    <div className="stack">
      <header className="page-head"><div><h1>Welcome, {me.firstName}</h1><p className="muted">{ROLE(me.role)}</p></div></header>
      <dl className="facts">
        <dt>Work email</dt><dd>{me.email}</dd>
        <dt>Approval limit</dt><dd>{me.approvalLimitUgx > 0 ? `UGX ${me.approvalLimitUgx.toLocaleString('en-UG')}` : 'None'}</dd>
        <dt>Health answers</dt><dd>{me.healthAccess ? 'You can see them' : 'Hidden for you'}</dd>
      </dl>
      {error && <p className="error" role="alert">{error}</p>}
      {apps && (
        <section className="panel-card">
          <h3>Applications waiting</h3>
          {apps.length === 0 ? <p className="muted">Nothing is waiting.</p> : (
            <table className="table">
              <thead><tr><th>Application</th><th>Stage</th><th>Waited</th><th /></tr></thead>
              <tbody>{[...apps].sort((a, b) => b.waitingSeconds - a.waitingSeconds).slice(0, SHOWN).map((r) => (
                <tr key={r.id}><td>{r.number}<span className="sub">{r.client} · {r.product}</span></td><td>{r.stage}</td>
                  <td>{r.clockPaused ? `${waited(r.waitingSeconds)} · paused` : waited(r.waitingSeconds)}</td>
                  <td className="right"><Link className="link" to={`/applications/${r.id}`}>Open ›</Link></td></tr>
              ))}</tbody>
            </table>
          )}
          {apps.length > SHOWN && <Link className="link" to="/applications">All {apps.length} applications ›</Link>}
        </section>
      )}
      {claims && (
        <section className="panel-card">
          <h3>Claims waiting</h3>
          {claims.length === 0 ? <p className="muted">Nothing is waiting.</p> : (
            <table className="table">
              <thead><tr><th>Claim</th><th>Stage</th><th>Waited</th><th /></tr></thead>
              <tbody>{[...claims].sort((a, b) => Number(b.overdue) - Number(a.overdue) || b.waitingSeconds - a.waitingSeconds).slice(0, SHOWN).map((r) => (
                <tr key={r.id}><td>{r.claimNo}<span className="sub">{r.clientName} · {r.typeLabel}</span></td>
                  <td>{r.stage}{r.overdue && <span className="sub">Past its target: write the client why</span>}</td>
                  <td>{r.docsRequested ? `${waited(r.waitingSeconds)} · paused` : waited(r.waitingSeconds)}</td>
                  <td className="right"><Link className="link" to={`/claims/${r.id}`}>Open ›</Link></td></tr>
              ))}</tbody>
            </table>
          )}
          {claims.length > SHOWN && <Link className="link" to="/claims">All {claims.length} claims ›</Link>}
        </section>
      )}
      {complaints && requests && (
        <section className="panel-card">
          <h3>Complaints and data requests to answer</h3>
          {complaints.length + requests.length === 0 ? <p className="muted">None open.</p> : (
            <table className="table">
              <thead><tr><th>Item</th><th>Due</th><th /></tr></thead>
              <tbody>
                {[...complaints.map((c) => ({ key: c.id, label: `Complaint ${c.ref} · ${c.clientName}`, due: c.replyBy, overdue: c.overdue, soon: c.dueSoon, to: '/complaints' })),
                  ...requests.map((r) => ({ key: r.id, label: `${TYPE_LABEL[r.type]} ${r.ref} · ${r.clientName}`, due: r.dueAt, overdue: r.overdue, soon: r.dueSoon, to: '/data-requests' }))]
                  .sort((a, b) => a.due.localeCompare(b.due)).slice(0, SHOWN).map((x) => (
                    <tr key={x.key}><td>{x.label}</td>
                      <td>{date(x.due)}{x.overdue && <span className="sub">Past its date</span>}{x.soon && <span className="sub">Due soon</span>}</td>
                      <td className="right"><Link className="link" to={x.to}>Open ›</Link></td></tr>
                  ))}
              </tbody>
            </table>
          )}
        </section>
      )}
      {behind && (
        <section className="panel-card">
          <h3>Policies behind on payments</h3>
          {behind.length === 0 ? <p className="muted">None.</p> : (
            <table className="table">
              <thead><tr><th>Policy</th><th>Position</th><th>Until</th></tr></thead>
              <tbody>{behind.slice(0, SHOWN).map((r) => (
                <tr key={r.id}><td>{r.number}<span className="sub">{r.client} · {r.productTitle}</span></td>
                  <td>{r.cancelRequested ? 'Cancellation awaiting approval' : r.status === 'paused' ? 'Paused' : 'In grace period'}</td>
                  <td>{r.graceUntil ? date(r.graceUntil) : r.pausedAt ? `paused ${date(r.pausedAt)}` : ''}</td></tr>
              ))}</tbody>
            </table>
          )}
        </section>
      )}
      {refused && (
        <section className="panel-card">
          <h3>Refused sign-ins in the last 7 days</h3>
          {refused.length === 0 ? <p className="muted">None.</p> : (
            <table className="table">
              <thead><tr><th>Account</th><th>Why</th><th>When</th></tr></thead>
              <tbody>{refused.map((r, i) => (
                <tr key={i}><td>{r.account}</td>
                  <td>{r.reason === 'wrong_domain' ? 'Not a work account in your domain' : 'Not invited, or access removed'}</td>
                  <td>{date(r.at)} {new Date(r.at).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })}</td></tr>
              ))}</tbody>
            </table>
          )}
        </section>
      )}
    </div>
  )
}
