import { useEffect, useState } from 'react'
import type { User } from 'oidc-client-ts'
import { BrowserRouter, Navigate, Route, Routes } from 'react-router'
import { fetchStaffMe, oidc } from './auth'
import { takeIdleSignOut, watchIdle } from './idle'
import { Layout } from './components/Layout'
import { Approvals } from './pages/Approvals'
import { ApplicationPage } from './pages/ApplicationPage'
import { Applications } from './pages/Applications'
import { ClaimPage } from './pages/ClaimPage'
import { Audit } from './pages/Audit'
import { Exports } from './pages/Exports'
import { Finance } from './pages/Finance'
import { SignIn } from './pages/SignIn'
import { Team } from './pages/Team'
import { Clients } from './pages/Clients'
import { Complaints } from './pages/Complaints'
import { DataRequests } from './pages/DataRequests'
import { Claims } from './pages/Claims'
import { Home } from './pages/Home'
import { Products } from './pages/Products'
import { VersionPage } from './pages/VersionPage'
import type { Problem, StaffMe } from './auth'
import './App.css'

type State =
  | { kind: 'loading' }
  | { kind: 'signedOut'; error?: string }
  | { kind: 'idle'; saved: string[] }
  | { kind: 'noAccess'; problem: Problem }
  | { kind: 'signedIn'; user: User; me: StaffMe }

// The sign-in code can be exchanged once only; React runs effects twice in development.
let pending: Promise<User | null> | null = null

function currentUser(): Promise<User | null> {
  if (!pending) {
    pending = window.location.pathname === '/callback'
      ? oidc.signinRedirectCallback().then((u) => { window.history.replaceState({}, '', '/'); return u })
      : oidc.getUser()
  }
  return pending
}

/** Staff sign-in (Figma 44), "No access yet" (45) and, once in, the signed-in shell. */
export default function App() {
  const [state, setState] = useState<State>({ kind: 'loading' })

  useEffect(() => {
    let live = true
    ;(async () => {
      try {
        const user = await currentUser()
        const idle = takeIdleSignOut()
        if (idle && (!user || user.expired)) return live && setState({ kind: 'idle', saved: idle.saved })
        if (!user || user.expired) return live && setState({ kind: 'signedOut' })
        const me = await fetchStaffMe(user)
        if (!live) return
        if ('role' in me) setState({ kind: 'signedIn', user, me })
        else if (me.status === 403) setState({ kind: 'noAccess', problem: me })
        else setState({ kind: 'signedOut', error: me.message })
      } catch (e) {
        if (live) setState({ kind: 'signedOut', error: e instanceof Error ? e.message : 'Sign-in failed' })
      }
    })()
    return () => { live = false }
  }, [])

  // Leaves the provider's session too, so "Back to sign in" can pick a different account
  const signOut = () => oidc.signoutRedirect().catch(() => oidc.removeUser().then(() => window.location.assign('/')))

  if (state.kind === 'loading') return <div className="split" />
  if (state.kind === 'signedIn') return <SignedIn me={state.me} onSignOut={signOut} />


  return (
    <div className="split">
      <aside className="brand">
        <p className="wordmark">UgaInsurance</p>
        <div>
          <h1>Staff dashboard</h1>
          <p>Applications, claims, questions and content for your insurer, in one place.</p>
        </div>
        <p className="footnote"><LockIcon /> For insurer staff only. Every sign-in and action is logged.</p>
      </aside>
      <main className="panel">
        {state.kind === 'idle' ? (
          <section className="card" aria-labelledby="idle-title">
            <div className="badge"><ShieldIcon /></div>
            <h2 id="idle-title">You were signed out</h2>
            <p className="muted">
              No activity for 15 minutes, so we signed you out to protect client records.
              {state.saved.length > 0 && ` What you were working on (${state.saved.join(', ')}) was saved as a draft.`}
            </p>
            <button className="primary" onClick={() => oidc.signinRedirect()}>Sign in again</button>
            <p className="small">Your administrator sets this time in Setup › Security and sign-in.</p>
          </section>
        ) : state.kind === 'signedOut' ? (
          <section className="card" aria-labelledby="signin-title">
            <h2 id="signin-title">Sign in</h2>
            <p className="muted">Sign in with your organisation account. UgaInsurance never sees your password.</p>
            {state.error && <p className="error" role="alert">{state.error}</p>}
            <button className="primary" onClick={() => oidc.signinRedirect()}>Sign in with your organisation account</button>
          </section>
        ) : (
          <section className="card" aria-labelledby="noaccess-title">
            <div className="badge"><ShieldIcon /></div>
            <h2 id="noaccess-title">
              {state.problem.code === 'wrong_domain' ? 'This account can’t be used here'
                : state.problem.code === 'second_factor_required' ? 'Sign in with your second step'
                : 'You are signed in, but not set up here'}
            </h2>
            <p className="muted">
              {state.problem.code === 'wrong_domain'
                ? 'Sign in with your work account from your insurer’s domain. Personal accounts can’t open the dashboard.'
                : state.problem.code === 'second_factor_required'
                  ? 'Your insurer requires a second step, such as a code from an authenticator app. Set it up with your organisation account and sign in again.'
                  : 'Your organisation account is not linked to a UgaInsurance staff account. Ask your administrator to invite you.'}
            </p>
            <button className="primary" onClick={signOut}>Back to sign in</button>
            <p className="small">Access removed? Your administrator can give it back.</p>
          </section>
        )}
      </main>
    </div>
  )
}

/** Signed in: the sidebar layout and the pages built so far. */
function SignedIn({ me, onSignOut }: { me: StaffMe; onSignOut: () => void }) {
  useEffect(() => {
    const stop = watchIdle(onSignOut)
    // The provider's session limit (12 hours): once the token cannot be renewed, sign out
    const expired = () => onSignOut()
    oidc.events.addAccessTokenExpired(expired)
    oidc.events.addSilentRenewError(expired)
    return () => {
      stop()
      oidc.events.removeAccessTokenExpired(expired)
      oidc.events.removeSilentRenewError(expired)
    }
  }, [onSignOut])
  return (
    <BrowserRouter>
      <Routes>
        <Route element={<Layout me={me} onSignOut={onSignOut} />}>
          <Route index element={<Home me={me} />} />
          <Route path="content" element={<Products me={me} mode="content" />} />
          <Route path="content/versions/:id" element={<VersionPage me={me} />} />
          <Route path="setup/products" element={<Products me={me} mode="setup" />} />
          <Route path="approvals" element={<Approvals me={me} />} />
          <Route path="applications" element={<Applications me={me} />} />
          <Route path="applications/:id" element={<ApplicationPage me={me} />} />
          <Route path="claims" element={<Claims me={me} />} />
          <Route path="sign-in" element={<SignIn me={me} />} />
          <Route path="team" element={<Team me={me} />} />
          <Route path="payments" element={<Finance me={me} />} />
          <Route path="exports" element={<Exports me={me} />} />
          <Route path="audit" element={<Audit me={me} />} />
          <Route path="clients" element={<Clients me={me} />} />
          <Route path="complaints" element={<Complaints me={me} />} />
          <Route path="data-requests" element={<DataRequests me={me} />} />
          <Route path="claims/:id" element={<ClaimPage />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Route>
      </Routes>
    </BrowserRouter>
  )
}

function LockIcon() {
  return (
    <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
      <rect x="5" y="11" width="14" height="10" rx="2" /><path d="M8 11V7a4 4 0 0 1 8 0v4" />
    </svg>
  )
}

function ShieldIcon() {
  return (
    <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="#276b66" strokeWidth="2" aria-hidden="true">
      <path d="M12 3 4 6v6c0 5 3.5 8 8 9 4.5-1 8-4 8-9V6l-8-3Z" />
    </svg>
  )
}
