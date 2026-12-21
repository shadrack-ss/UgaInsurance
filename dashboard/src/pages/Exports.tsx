import { useState } from 'react'
import { INSURER, oidc } from '../auth'
import type { StaffMe } from '../auth'

const FILES: [string, string, string][] = [
  ['policies', 'Policies', 'Who holds which cover, from when to when, and its state.'],
  ['payments', 'Payments', 'Amount, provider, outcome and receipt number, for matching the ledger.'],
  ['claims', 'Claims', 'Number, state, amounts and dates. Never what the client wrote.'],
]

/**
 * Export for the core system (FR-S-05, EIR-05): CSV files of what is new or changed since a date. A daily copy is
 * also written to a folder when the insurer sets one up. Every download is logged. Finance and administrators only.
 */
export function Exports({ me }: { me: StaffMe }) {
  const [since, setSince] = useState(new Date().toISOString().slice(0, 10))
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState<string | null>(null)
  if (me.role !== 'finance_officer' && me.role !== 'administrator') {
    return <div className="stack"><h1>Export</h1><p className="muted">The export is for finance officers and administrators.</p></div>
  }

  async function download(kind: string) {
    setBusy(kind)
    setError(null)
    try {
      const user = await oidc.getUser()
      const res = await fetch(`/v1/staff/exports/${kind}.csv?since=${since}`, {
        headers: { 'X-Insurer': INSURER, ...(user ? { Authorization: `Bearer ${user.access_token}` } : {}) },
      })
      if (!res.ok) throw new Error((await res.json().catch(() => ({}))).message ?? 'The export did not work.')
      const url = URL.createObjectURL(await res.blob())
      const a = document.createElement('a')
      a.href = url
      a.download = `${kind}-${since}.csv`
      a.click()
      URL.revokeObjectURL(url)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(null)
    }
  }

  return (
    <div className="stack">
      <header className="page-head"><div><h1>Export for the core system</h1><p className="muted">New and changed rows since a date, as CSV</p></div></header>
      {error && <p className="error" role="alert">{error}</p>}
      <label>Since <input type="date" value={since} onChange={(e) => setSince(e.target.value)} /></label>
      {FILES.map(([kind, label, what]) => (
        <section className="panel-card" key={kind}>
          <h3>{label}</h3><p className="muted">{what}</p>
          <button className="primary" disabled={busy === kind || !since} onClick={() => download(kind)}>{busy === kind ? 'Preparing…' : 'Download CSV'}</button>
        </section>
      ))}
    </div>
  )
}
