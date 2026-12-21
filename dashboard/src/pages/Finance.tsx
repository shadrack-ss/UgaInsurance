import { useEffect, useState } from 'react'
import { api, ApiError, date, ugx } from '../api'
import type { FailedPayment, FinanceSummary, UnmatchedPayment } from '../api'
import type { StaffMe } from '../auth'

type PolicyInState = { id: string; number: string; productTitle: string; client: string; status: string; since: string }
const STATES: Record<string, string> = { active: 'Active', awaiting_payment: 'Waiting for first payment', grace_period: 'In grace period',
  paused: 'Paused', cancelled: 'Cancelled', expired: 'Expired' }

/** Policies in one state, oldest change first (FR-S-15). */
function PoliciesByState() {
  const [status, setStatus] = useState('active')
  const [rows, setRows] = useState<PolicyInState[]>([])
  useEffect(() => { api<PolicyInState[]>('GET', `/staff/policies?status=${status}`).then(setRows).catch(() => setRows([])) }, [status])
  return (
    <section className="panel-card">
      <h3>Policies by state</h3>
      <label>State <select value={status} onChange={(e) => setStatus(e.target.value)}>
        {Object.entries(STATES).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></label>
      {rows.length === 0 ? <p className="muted">None.</p> : (
        <table className="table"><thead><tr><th>Policy</th><th>Cover</th><th>Client</th><th>Since</th></tr></thead>
          <tbody>{rows.map((r) => <tr key={r.id}><td>{r.number}<span className="sub">ID {r.id}</span></td><td>{r.productTitle}</td><td>{r.client}</td><td>{date(r.since)}</td></tr>)}</tbody></table>
      )}
    </section>
  )
}

/**
 * Finance (FR-S-16): what came in, which payments failed or timed out, and money that matched no payment. Unmatched
 * money is never dropped: a person matches it to a policy (the amount must be what is due, and the client gets a
 * receipt) or marks it to be paid back. Refunds themselves are not built yet; "to be paid back" is a flag.
 */
export function Finance({ me }: { me: StaffMe }) {
  const [sum, setSum] = useState<FinanceSummary | null>(null)
  const [failed, setFailed] = useState<FailedPayment[]>([])
  const [stray, setStray] = useState<UnmatchedPayment[]>([])
  const [policy, setPolicy] = useState<Record<string, string>>({})
  const [note, setNote] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)
  const allowed = me.role === 'finance_officer' || me.role === 'administrator'
  const fail = (e: ApiError) => setError(e.message)

  const load = () => {
    api<FinanceSummary>('GET', '/staff/finance/summary').then(setSum).catch(fail)
    api<FailedPayment[]>('GET', '/staff/finance/failed').then(setFailed).catch(fail)
    api<UnmatchedPayment[]>('GET', '/staff/finance/unmatched').then(setStray).catch(fail)
  }
  useEffect(() => { if (allowed) load() }, [allowed]) // eslint-disable-line react-hooks/exhaustive-deps

  if (!allowed) return <div className="stack"><h1>Payments</h1><p className="muted">Payments are for finance officers and administrators.</p></div>

  function act(id: string, path: string, body: unknown) {
    setError(null)
    api('POST', `/staff/finance/unmatched/${id}/${path}`, body).then(load).catch(fail)
  }

  return (
    <div className="stack">
      <header className="page-head"><div><h1>Payments</h1><p className="muted">Money in, payments that failed, and money that matched nothing</p></div></header>
      {error && <p className="error" role="alert">{error}</p>}
      {sum && (
        <dl className="facts">
          <dt>Received this month</dt><dd>{ugx(sum.receivedThisMonthUgx)} · {sum.paymentsThisMonth} payments</dd>
          <dt>Received in 30 days</dt><dd>{ugx(sum.receivedLast30DaysUgx)}</dd>
          <dt>Failed / timed out (30 days)</dt><dd>{sum.failedLast30Days} / {sum.timedOutLast30Days}</dd>
          <dt>Money matching nothing</dt><dd>{sum.unmatchedOpen === 0 ? 'None' : `${sum.unmatchedOpen} · ${ugx(sum.unmatchedOpenUgx)}`}</dd>
        </dl>
      )}
      <section className="panel-card">
        <h3>Money that matched no payment</h3>
        {stray.length === 0 ? <p className="muted">None waiting.</p> : stray.map((u) => (
          <div key={u.id} className="panel-card">
            <p><strong>{u.amountUgx != null ? ugx(u.amountUgx) : 'Amount not given'}</strong> · {u.provider === 'mtn' ? 'MTN' : 'Airtel'} · {u.payerPhone ?? 'phone not given'}
              <span className="sub">Reference {u.reference ?? '—'} · received {date(u.receivedAt)}</span></p>
            <div className="row"><input aria-label="Policy ID" placeholder="Policy ID to match it to" value={policy[u.id] ?? ''} onChange={(e) => setPolicy({ ...policy, [u.id]: e.target.value })} />
              <button className="primary" disabled={!policy[u.id]} onClick={() => act(u.id, 'match', { policyId: policy[u.id] })}>Match to this policy</button></div>
            <div className="row"><input aria-label="Who to pay back" placeholder="Who to pay back, and why" value={note[u.id] ?? ''} onChange={(e) => setNote({ ...note, [u.id]: e.target.value })} />
              <button className="link" disabled={(note[u.id] ?? '').trim().length < 10} onClick={() => act(u.id, 'refund-due', { note: note[u.id] })}>Mark to be paid back</button></div>
          </div>
        ))}
      </section>
      <section className="panel-card">
        <h3>Failed and timed-out payments</h3>
        {failed.length === 0 ? <p className="muted">None in the last 30 days.</p> : (
          <table className="table"><thead><tr><th>Payment</th><th>Policy</th><th className="right">Amount</th><th>Why</th><th>When</th></tr></thead>
            <tbody>{failed.map((f) => (
              <tr key={f.id}><td>{f.reference}<span className="sub">{f.clientName}</span></td><td>{f.policyNumber}</td><td className="right">{ugx(f.amountUgx)}</td>
                <td>{f.status === 'timed_out' ? 'No answer in 10 minutes' : f.reason ?? 'Refused'}</td><td>{date(f.at)}</td></tr>
            ))}</tbody></table>
        )}
      </section>
      <PoliciesByState />
    </div>
  )
}
