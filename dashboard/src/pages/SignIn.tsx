import { useEffect, useState } from 'react'
import { api, ApiError } from '../api'
import type { SignInSettings, SignInView } from '../api'
import type { StaffMe } from '../auth'

const PROVIDERS: [string, string][] = [['google_workspace', 'Google Workspace'], ['microsoft_entra', 'Microsoft work account'], ['oidc', 'Another OpenID Connect provider']]

/**
 * Staff sign-in (FR-S-19): which provider and which work-email domain may open the dashboard. A wrong value locks
 * every member of staff out, so a change is only a request until a second administrator agrees on the Approvals
 * screen, and the new domain must be the one your own email is in.
 */
export function SignIn({ me }: { me: StaffMe }) {
  const [view, setView] = useState<SignInView | null>(null)
  const [f, setF] = useState<SignInSettings | null>(null)
  const [reason, setReason] = useState('')
  const [sent, setSent] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const fail = (e: ApiError) => setError(e.message)

  useEffect(() => {
    if (me.role === 'administrator') api<SignInView>('GET', '/staff/sign-in-settings').then((v) => { setView(v); setF(v.current) }).catch(fail)
  }, [me.role])

  if (me.role !== 'administrator') return <div className="stack"><h1>Staff sign-in</h1><p className="muted">Sign-in settings are managed by administrators.</p></div>
  if (!f) return <div className="stack"><h1>Staff sign-in</h1>{error ? <p className="error" role="alert">{error}</p> : <p className="muted">Loading…</p>}</div>
  const set = (k: keyof SignInSettings, v: string | boolean) => setF({ ...f, [k]: v })

  function send() {
    setError(null)
    api('POST', '/staff/sign-in-settings', { ...f, reason }).then(() => { setSent(true); setReason('') }).catch(fail)
  }

  return (
    <div className="stack">
      <header className="page-head"><div><h1>Staff sign-in</h1><p className="muted">Changes need a second administrator. A wrong value locks everyone out.</p></div></header>
      {error && <p className="error" role="alert">{error}</p>}
      {sent && <p className="note" role="status">Sent. A second administrator has to agree on the Approvals screen before anything changes.</p>}
      {view?.pending.map((p) => <p key={p.id} className="note">Waiting for a second administrator: {p.summary}</p>)}
      <section className="panel-card">
        <label>Provider<select value={f.provider} onChange={(e) => set('provider', e.target.value)}>
          {PROVIDERS.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</select></label>
        <label>Work-email domain<input value={f.domain} onChange={(e) => set('domain', e.target.value)} placeholder="insurer.co.ug" /></label>
        <label>Issuer<input value={f.issuer} onChange={(e) => set('issuer', e.target.value)} /></label>
        <label>Audience<input value={f.audience} onChange={(e) => set('audience', e.target.value)} /></label>
        <label>Dashboard client ID<input value={f.clientId} onChange={(e) => set('clientId', e.target.value)} /></label>
        <label className="check"><input type="checkbox" checked={f.requireSecondFactor} onChange={(e) => set('requireSecondFactor', e.target.checked)} /> Require a second factor</label>
        <label>Why? (a second administrator will read this)
          <textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} maxLength={2000} /></label>
        <p><button className="primary" disabled={reason.trim().length < 10 || (view?.pending.length ?? 0) > 0} onClick={send}>Ask to change</button></p>
      </section>
    </div>
  )
}
