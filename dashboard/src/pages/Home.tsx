import type { StaffMe } from '../auth'
import { ROLE } from '../api'

/** Placeholder until the waiting board (Day 8). */
export function Home({ me }: { me: StaffMe }) {
  return (
    <div className="stack">
      <header className="page-head"><div><h1>Welcome, {me.firstName}</h1><p className="muted">{ROLE(me.role)}</p></div></header>
      <dl className="facts">
        <dt>Work email</dt><dd>{me.email}</dd>
        <dt>Approval limit</dt><dd>{me.approvalLimitUgx > 0 ? `UGX ${me.approvalLimitUgx.toLocaleString('en-UG')}` : 'None'}</dd>
        <dt>Health answers</dt><dd>{me.healthAccess ? 'You can see them' : 'Hidden for you'}</dd>
      </dl>
      <p className="muted">The waiting board arrives on Day 8. Content, Approvals and Setup work now.</p>
    </div>
  )
}
