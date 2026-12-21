import { useEffect, useState } from 'react'
import { api, ApiError, ROLE, ugx } from '../api'
import type { TeamMember } from '../api'
import type { StaffMe } from '../auth'

const ROLES = ['underwriter', 'claims_officer', 'claims_manager', 'content_editor', 'compliance_officer', 'finance_officer', 'administrator']

/**
 * Staff, roles and limits (FR-S-11). Every change here is only a request: a second administrator agrees on the
 * Approvals screen, and nothing changes before that. A limit cannot go above its role's ceiling, and the
 * health-data permission is offered only to underwriters and claims officers.
 */
export function Team({ me }: { me: StaffMe }) {
  const [team, setTeam] = useState<TeamMember[] | null>(null)
  const [one, setOne] = useState<TeamMember | null>(null)
  const [role, setRole] = useState('')
  const [limit, setLimit] = useState('')
  const [reason, setReason] = useState('')
  const [sent, setSent] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const fail = (e: ApiError) => setError(e.message)

  const load = () => api<TeamMember[]>('GET', '/staff/team').then((t) => { setTeam(t); setOne((o) => (o ? t.find((m) => m.id === o.id) ?? null : o)) }).catch(fail)
  useEffect(() => { if (me.role === 'administrator') load() }, [me.role]) // eslint-disable-line react-hooks/exhaustive-deps

  if (me.role !== 'administrator') return <div className="stack"><h1>Team</h1><p className="muted">Roles and limits are managed by administrators.</p></div>

  function ask(path: string, body: Record<string, unknown>) {
    if (!one) return
    setError(null)
    setSent(null)
    api('POST', `/staff/team/${one.id}/${path}`, { ...body, reason }).then(() => {
      setSent('Sent. A second administrator has to agree on the Approvals screen before anything changes.')
      setReason(''); setRole(''); setLimit(''); load()
    }).catch(fail)
  }

  if (one) {
    const busy = one.pending.length > 0
    return (
      <div className="stack">
        <header className="page-head"><div><h1>{one.name}</h1><p className="muted">{one.email} · {ROLE(one.role)}</p></div>
          <button className="link" onClick={() => { setOne(null); setSent(null); setError(null) }}>‹ Back to the team</button></header>
        {error && <p className="error" role="alert">{error}</p>}
        {sent && <p className="note" role="status">{sent}</p>}
        <dl className="facts">
          <dt>Approval limit</dt><dd>{ugx(one.limitUgx)} (this role can go up to {ugx(one.ceilingUgx)})</dd>
          <dt>Health answers</dt><dd>{one.health ? 'Can see them' : one.healthEligible ? 'Cannot see them' : 'Not available for this role'}</dd>
        </dl>
        {one.pending.map((p) => <p key={p.id} className="note">Waiting for a second administrator: {p.summary}</p>)}
        <label>Why? (a second administrator will read this)
          <textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} maxLength={2000} /></label>
        <section className="panel-card"><h3>Role</h3>
          <select aria-label="New role" value={role} onChange={(e) => setRole(e.target.value)}>
            <option value="">Choose…</option>{ROLES.filter((r) => r !== one.role).map((r) => <option key={r} value={r}>{ROLE(r)}</option>)}</select>{' '}
          <button className="primary" disabled={busy || !role || reason.trim().length < 10} onClick={() => ask('role', { role })}>Ask to change the role</button></section>
        <section className="panel-card"><h3>Approval limit</h3>
          <input aria-label="New limit in UGX" inputMode="numeric" placeholder="UGX" value={limit} onChange={(e) => setLimit(e.target.value.replace(/\D/g, ''))} />{' '}
          <button className="primary" disabled={busy || !limit || reason.trim().length < 10} onClick={() => ask('limit', { limitUgx: Number(limit) })}>Ask to change the limit</button></section>
        {one.healthEligible && (
          <section className="panel-card"><h3>Health-data permission</h3>
            <button className="primary" disabled={busy || reason.trim().length < 10} onClick={() => ask('health', { grant: !one.health })}>
              {one.health ? 'Ask to take it away' : 'Ask to give it'}</button></section>
        )}
      </div>
    )
  }

  return (
    <div className="stack">
      <header className="page-head"><div><h1>Team</h1><p className="muted">Roles, limits and the health-data permission. Changes need a second administrator.</p></div></header>
      {error && <p className="error" role="alert">{error}</p>}
      {team && (
        <table className="table"><thead><tr><th>Name</th><th>Role</th><th className="right">Limit</th><th>Health answers</th><th /></tr></thead>
          <tbody>{team.map((m) => (
            <tr key={m.id}><td>{m.name}<span className="sub">{m.email}{m.removed ? ' · access removed' : ''}</span></td>
              <td>{ROLE(m.role)}{m.pending.length > 0 && <span className="sub">Change waiting for approval</span>}</td>
              <td className="right">{ugx(m.limitUgx)}</td><td>{m.health ? 'Yes' : m.healthEligible ? 'No' : '—'}</td>
              <td className="right"><button className="link" onClick={() => { setOne(m); setSent(null); setError(null) }}>Change ›</button></td></tr>
          ))}</tbody></table>
      )}
    </div>
  )
}
