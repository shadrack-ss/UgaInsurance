import { useEffect, useState } from 'react'
import type { StaffMe } from '../auth'
import { api, date, ROLE } from '../api'

type Refusal = { reason: string; account: string; provider: string; at: string }

/** Placeholder until the waiting board (Day 8). Administrators see refused sign-ins (SDD 5.2.1 iv). */
export function Home({ me }: { me: StaffMe }) {
  const [refused, setRefused] = useState<Refusal[] | null>(null)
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
      <p className="muted">The waiting board arrives on Day 8. Content, Approvals and Setup work now.</p>
    </div>
  )
}
