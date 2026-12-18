import { useEffect, useState } from 'react'
import type { User } from 'oidc-client-ts'
import { BrowserRouter, Navigate, Route, Routes } from 'react-router'
import { fetchStaffMe, oidc } from './auth'
import { Layout } from './components/Layout'
import { Approvals } from './pages/Approvals'
import { Home } from './pages/Home'
import { Products } from './pages/Products'
import { VersionPage } from './pages/VersionPage'
import type { Problem, StaffMe } from './auth'
import './App.css'

type State =
  | { kind: 'loading' }
  | { kind: 'signedOut'; error?: string }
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
        {state.kind === 'signedOut' ? (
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
              {state.problem.code === 'wrong_domain' ? 'This account can’t be used here' : 'You are signed in, but not set up here'}
            </h2>
            <p className="muted">
              {state.problem.code === 'wrong_domain'
                ? 'Sign in with your work account from your insurer’s domain. Personal accounts can’t open the dashboard.'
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
  return (
    <BrowserRouter>
      <Routes>
        <Route element={<Layout me={me} onSignOut={onSignOut} />}>
          <Route index element={<Home me={me} />} />
          <Route path="content" element={<Products me={me} mode="content" />} />
          <Route path="content/versions/:id" element={<VersionPage me={me} />} />
          <Route path="setup/products" element={<Products me={me} mode="setup" />} />
          <Route path="approvals" element={<Approvals me={me} />} />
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
