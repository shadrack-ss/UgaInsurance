import { NavLink, Outlet } from 'react-router'
import type { StaffMe } from '../auth'
import { ROLE } from '../api'

type Item = { to: string; label: string; icon: string; ready?: boolean }

/** The sidebar from the Figma dashboard frames. Items arrive as their build day lands. */
const ITEMS: Item[] = [
  { to: '/', label: 'Waiting board', icon: 'M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z', ready: true },
  { to: '/applications', label: 'Applications', icon: 'M7 3h7l5 5v13H7V3Zm7 0v5h5', ready: true },
  { to: '/claims', label: 'Claims', icon: 'M8 4h8v3H8zM6 6h12v15H6z', ready: true },
  { to: '/questions', label: 'Questions', icon: 'M4 12a8 8 0 1 1 3 6.2L4 20l1-3.5A8 8 0 0 1 4 12Z' },
  { to: '/complaints', label: 'Complaints', icon: 'M6 21V4h11l-2 4 2 4H6', ready: true },
  { to: '/data-requests', label: 'Data requests', icon: 'M5 4h14v16H5zM9 9h6M9 13h6', ready: true },
  { to: '/clients', label: 'Clients', icon: 'M9 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6Zm-6 9a6 6 0 0 1 12 0M16 5a3 3 0 0 1 0 6m5 9a5 5 0 0 0-3-4.6', ready: true },
  { to: '/policies', label: 'Policies', icon: 'M12 3 4 6v6c0 5 3.5 8 8 9 4.5-1 8-4 8-9V6l-8-3Z' },
  { to: '/payments', label: 'Payments', icon: 'M3 6h18v12H3zM3 10h18', ready: true },
  { to: '/approvals', label: 'Approvals', icon: 'M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01', ready: true },
  { to: '/content', label: 'Content', icon: 'M5 4h14v12H9l-4 4V4Z', ready: true },
  { to: '/analytics', label: 'Reading analytics', icon: 'M4 20h16M7 16v-5M12 16V8M17 16v-3' },
  { to: '/reports', label: 'Reports', icon: 'M4 20h16M7 16v-3M12 16V9M17 16v-6' },
  { to: '/team', label: 'Team', icon: 'M9 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6Zm-6 9a6 6 0 0 1 12 0M17 8h4m-2-2v4', ready: true },
  { to: '/sign-in', label: 'Staff sign-in', icon: 'M15 3h4a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-4M10 17l5-5-5-5M15 12H3', ready: true },
  { to: '/exports', label: 'Export', icon: 'M12 3v12m0 0-4-4m4 4 4-4M4 19h16', ready: true },
  { to: '/audit', label: 'Audit log', icon: 'M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01', ready: true },
  { to: '/setup/products', label: 'Setup', icon: 'M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6Zm7.4-3a7.4 7.4 0 0 0-.1-1.2l2-1.6-2-3.4-2.4 1a7 7 0 0 0-2-1.2L14.5 3h-4l-.4 2.6a7 7 0 0 0-2 1.2l-2.4-1-2 3.4 2 1.6a7.4 7.4 0 0 0 0 2.4l-2 1.6 2 3.4 2.4-1a7 7 0 0 0 2 1.2l.4 2.6h4l.4-2.6a7 7 0 0 0 2-1.2l2.4 1 2-3.4-2-1.6c.1-.4.1-.8.1-1.2Z', ready: true },
]

export function Layout({ me, onSignOut }: { me: StaffMe; onSignOut: () => void }) {
  const name = [me.firstName, me.middleName, me.surname].filter(Boolean).join(' ')
  return (
    <div className="shell">
      <nav className="sidebar" aria-label="Main">
        <p className="wordmark">UgaInsurance</p>
        <ul>
          {ITEMS.map((i) => (
            <li key={i.to}>
              {i.ready ? (
                <NavLink to={i.to} end={i.to === '/'} className={({ isActive }) => (isActive ? 'nav active' : 'nav')}>
                  <Icon d={i.icon} /> {i.label}
                </NavLink>
              ) : (
                <span className="nav soon" title="Arrives in a later build day"><Icon d={i.icon} /> {i.label}</span>
              )}
            </li>
          ))}
        </ul>
        <div className="me">
          <strong>{name}</strong>
          <span>{ROLE(me.role)}</span>
          <button className="link light" onClick={onSignOut}>Sign out</button>
        </div>
      </nav>
      <main className="page"><Outlet /></main>
    </div>
  )
}

export function Icon({ d, size = 18 }: { d: string; size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8"
      strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d={d} /></svg>
  )
}

export function Badge({ tone, children }: { tone: 'live' | 'draft' | 'waiting' | 'open' | 'done' | 'back'; children: React.ReactNode }) {
  return <span className={`badge-pill ${tone}`}>{children}</span>
}
