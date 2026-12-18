import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { api, ApiError, date } from '../api'
import type { ProductRow, Version } from '../api'
import type { StaffMe } from '../auth'
import { Badge } from '../components/Layout'

const CATEGORY: Record<string, string> = {
  motor: 'Motor', fire_property: 'Fire and property', marine: 'Marine', personal_accident: 'Accident', health: 'Health',
  life: 'Life', funeral: 'Funeral', agriculture: 'Agriculture', micro: 'Micro',
}
const FREQ: Record<string, string> = { monthly: 'monthly', quarterly: 'quarterly', half_yearly: 'every 6 months', yearly: 'yearly' }
const pay = (f: string[]) => (f.length ? f.map((x) => FREQ[x] ?? x).join(', ').replace(/^./, (c) => c.toUpperCase()) : '—')

/** Figma 103 · Products and pricing; also the Content list ("Open" goes to the version). */
export function Products({ me, mode }: { me: StaffMe; mode: 'setup' | 'content' }) {
  const [rows, setRows] = useState<ProductRow[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [adding, setAdding] = useState(false)
  const navigate = useNavigate()
  const canAdd = ['administrator', 'content_editor'].includes(me.role)
  const isEditor = me.role === 'content_editor'

  const load = () => api<ProductRow[]>('GET', '/staff/products').then(setRows).catch((e: ApiError) => setError(e.message))
  useEffect(() => { void load() }, [])

  /** The editor starts a draft (copied from the live version); everyone else opens what exists. */
  async function open(p: ProductRow) {
    const existing = p.open ?? p.live
    if (!(isEditor && mode === 'content' && !p.open)) {
      if (existing) navigate(`/content/versions/${existing.id}`)
      return
    }
    try {
      const v = await api<Version>('POST', `/staff/products/${p.id}/versions`, { language: 'en' })
      navigate(`/content/versions/${v.id}`)
    } catch (e) {
      setError((e as ApiError).message)
    }
  }

  return (
    <div className="stack">
      <header className="page-head">
        <div>
          <h1>{mode === 'setup' ? 'Products and pricing' : 'Content'}</h1>
          <p className="muted">
            {rows ? `${rows.length} product${rows.length === 1 ? '' : 's'} · ` : ''}
            {mode === 'setup' ? 'a product reaches clients only after compliance approves it'
              : 'the cards clients read before they buy, one version at a time'}
          </p>
        </div>
        {canAdd && mode === 'setup' && <button className="primary wide" onClick={() => setAdding(true)}>Add product</button>}
      </header>
      {error && <p className="error" role="alert">{error}</p>}
      <table className="table">
        <thead><tr><th>Product</th><th>Category</th><th>How clients can pay</th><th>Live version</th><th>Status</th><th /></tr></thead>
        <tbody>
          {rows?.map((p) => (
            <tr key={p.id}>
              <td><strong>{p.name}</strong>{p.summary && <span className="sub">{p.summary}</span>}</td>
              <td>{CATEGORY[p.category] ?? p.category}</td>
              <td>{pay(p.paymentFrequencies)}</td>
              <td>{p.live ? `v${p.live.versionNo} · since ${date(p.live.publishedAt)}` : 'Not live yet'}</td>
              <td><Status p={p} /></td>
              <td className="right">
                <button className="link" onClick={() => open(p)}>
                  {isEditor && mode === 'content' && !p.open ? (p.live ? 'New version ›' : 'Write cards ›') : 'Open ›'}
                </button>
              </td>
            </tr>
          ))}
          {rows?.length === 0 && <tr><td colSpan={6} className="muted">No products yet.</td></tr>}
        </tbody>
      </table>
      {mode === 'setup' && (
        <section className="panel-card">
          <h3>Before a product can go live</h3>
          <ul className="checks">
            <li>Payment options filled in</li>
            <li>Policy cards written, with comprehension checks on the key facts</li>
            <li>Every key-fact card names its policy clauses</li>
            <li>Compliance officer approved the version</li>
          </ul>
        </section>
      )}
      {adding && <AddProduct onClose={() => setAdding(false)} onSaved={() => { setAdding(false); void load() }} />}
    </div>
  )
}

function Status({ p }: { p: ProductRow }) {
  if (p.open?.status === 'in_review') return <Badge tone="waiting">Draft v{p.open.versionNo} waiting approval</Badge>
  if (p.open?.status === 'approved') return <Badge tone="waiting">v{p.open.versionNo} approved, publishes soon</Badge>
  if (p.open) return <Badge tone="draft">Draft v{p.open.versionNo}</Badge>
  if (p.live) return <Badge tone="live">Live</Badge>
  return <Badge tone="draft">No content yet</Badge>
}

function AddProduct({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const [f, setF] = useState({ name: '', code: '', summary: '', category: 'motor', businessClass: 'general', claimNoticeDays: 30 })
  const [freq, setFreq] = useState<string[]>(['yearly'])
  const [error, setError] = useState<ApiError | null>(null)
  const [busy, setBusy] = useState(false)
  async function save() {
    setBusy(true)
    try {
      await api('POST', '/staff/products', { ...f, code: f.code || f.name, paymentFrequencies: freq })
      onSaved()
    } catch (e) {
      setError(e as ApiError)
    } finally {
      setBusy(false)
    }
  }
  return (
    <div className="modal-back" role="dialog" aria-modal="true" aria-labelledby="add-title">
      <div className="modal">
        <h2 id="add-title">Add product</h2>
        <label>Name<input value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} autoFocus /></label>
        <label>Short code<input value={f.code} placeholder="e.g. motor-comp" onChange={(e) => setF({ ...f, code: e.target.value })} /></label>
        <label>One line for lists<input value={f.summary} onChange={(e) => setF({ ...f, summary: e.target.value })} /></label>
        <div className="row2">
          <label>Category
            <select value={f.category} onChange={(e) => setF({ ...f, category: e.target.value })}>
              {Object.entries(CATEGORY).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </select>
          </label>
          <label>Business
            <select value={f.businessClass} onChange={(e) => setF({ ...f, businessClass: e.target.value })}>
              <option value="general">General</option><option value="life">Life</option>
            </select>
          </label>
        </div>
        <fieldset><legend>How clients can pay</legend>
          {Object.entries(FREQ).map(([k, v]) => (
            <label key={k} className="inline">
              <input type="checkbox" checked={freq.includes(k)}
                onChange={(e) => setFreq(e.target.checked ? [...freq, k] : freq.filter((x) => x !== k))} /> {v}
            </label>
          ))}
        </fieldset>
        <label>Days to report a claim<input type="number" min={1} value={f.claimNoticeDays}
          onChange={(e) => setF({ ...f, claimNoticeDays: Number(e.target.value) })} /></label>
        {error && <p className="error" role="alert">{error.message}</p>}
        <div className="actions"><button className="secondary" onClick={onClose}>Cancel</button>
          <button className="primary" onClick={save} disabled={busy || !f.name.trim()}>Add product</button></div>
      </div>
    </div>
  )
}
