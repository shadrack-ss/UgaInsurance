import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { api, ApiError, date } from '../api'
import type { ClaimType, ProductRow, Version } from '../api'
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
  const [editing, setEditing] = useState<ProductRow | null>(null)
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
              <td><Status p={p} />
                {p.pendingChange && <span className="sub">Change v{p.pendingChange.version} {p.pendingChange.status === 'approved'
                  ? `approved, applies ${date(p.pendingChange.activeFrom)}` : 'waiting for compliance'}</span>}</td>
              <td className="right">
                {mode === 'setup' && canAdd && !p.pendingChange && <button className="link" onClick={() => setEditing(p)}>Edit</button>}{' '}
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
      {adding && <ProductForm onClose={() => setAdding(false)} onSaved={() => { setAdding(false); void load() }} />}
      {editing && <ProductForm product={editing} onClose={() => setEditing(null)} onSaved={() => { setEditing(null); void load() }} />}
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

const slug = (text: string, fallback: string) => text.toLowerCase().replace(/[^a-z0-9]+/g, '_').replace(/^_+|_+$/g, '').slice(0, 30) || fallback

/**
 * The claim types of a product and the documents each asks for (FR-C-01, FR-C-02). A type marked "health details" is
 * shown only to officers with the health-data permission (FR-S-18); a document marked "taken in the app" must be a
 * photo with its time and place. Codes are made from the wording when it is saved, and kept after that.
 */
function ClaimTypesEditor({ types, onChange }: { types: ClaimType[]; onChange: (t: ClaimType[]) => void }) {
  const set = (i: number, t: ClaimType) => onChange(types.map((x, j) => (j === i ? t : x)))
  return (
    <fieldset><legend>What clients can claim for</legend>
      {types.map((t, i) => (
        <div key={i} className="panel-card">
          <label>What happened (as the client reads it)
            <input value={t.label} maxLength={100} onChange={(e) => set(i, { ...t, label: e.target.value })} /></label>
          <label>A line of explanation
            <input value={t.description} maxLength={200} onChange={(e) => set(i, { ...t, description: e.target.value })} /></label>
          <label className="inline"><input type="checkbox" checked={t.health} onChange={(e) => set(i, { ...t, health: e.target.checked })} /> Describes an illness, injury or treatment (health details)</label>
          {t.checklist.map((c, k) => (
            <div className="row" key={k}>
              <input aria-label="Document asked for" placeholder="Document, e.g. Death certificate" value={c.label} maxLength={160}
                onChange={(e) => set(i, { ...t, checklist: t.checklist.map((x, m) => (m === k ? { ...x, label: e.target.value } : x)) })} />
              <label className="inline"><input type="checkbox" checked={c.required} onChange={(e) => set(i, { ...t, checklist: t.checklist.map((x, m) => (m === k ? { ...x, required: e.target.checked } : x)) })} /> Needed</label>
              <label className="inline"><input type="checkbox" checked={!!c.photo} onChange={(e) => set(i, { ...t, checklist: t.checklist.map((x, m) => (m === k ? { ...x, photo: e.target.checked } : x)) })} /> Taken in the app</label>
              <button type="button" className="link" onClick={() => set(i, { ...t, checklist: t.checklist.filter((_, m) => m !== k) })}>Remove</button>
            </div>
          ))}
          <p><button type="button" className="link" onClick={() => set(i, { ...t, checklist: [...t.checklist, { key: '', label: '', kind: 'other', required: true }] })}>Add a document</button>{' '}
            <button type="button" className="link" onClick={() => onChange(types.filter((_, j) => j !== i))}>Remove this claim type</button></p>
        </div>
      ))}
      <button type="button" className="link" onClick={() => onChange([...types, { code: '', label: '', health: false, description: '', checklist: [] }])}>Add a claim type</button>
    </fieldset>
  )
}

/**
 * Add a product, or change one. A product with live content is client-facing, so a change is
 * sent to compliance with a reason and a date it applies from (FR-S-10).
 */
function ProductForm({ product, onClose, onSaved }: { product?: ProductRow; onClose: () => void; onSaved: () => void }) {
  const [f, setF] = useState({
    name: product?.name ?? '', code: product?.code ?? '', summary: product?.summary ?? '', category: product?.category ?? 'motor',
    businessClass: product?.businessClass ?? 'general', claimNoticeDays: product?.claimNoticeDays ?? 30,
  })
  const [freq, setFreq] = useState<string[]>(product?.paymentFrequencies ?? ['yearly'])
  const [rules, setRules] = useState({ graceDays: product?.graceDays ?? 30, pauseDays: product?.pauseDays ?? 30, cancelAfterDays: product?.cancelAfterDays ?? 90 })
  const [types, setTypes] = useState<ClaimType[]>(product?.claimTypes ?? [])
  const [reason, setReason] = useState('')
  const [from, setFrom] = useState('')
  const [error, setError] = useState<ApiError | null>(null)
  const [busy, setBusy] = useState(false)
  const live = !!product?.live
  /** A code or key already given is kept; a new one is made from the wording, once, at save time. */
  const finished = () => types.map((t, i) => ({
    ...t, code: t.code || slug(t.label, `type_${i + 1}`),
    checklist: t.checklist.map((c, k) => ({ ...c, key: c.key || slug(c.label, `doc_${k + 1}`) })),
  }))
  const typesOk = types.every((t) => t.label.trim() && t.checklist.every((c) => c.label.trim()))
  async function save() {
    setBusy(true)
    try {
      if (product) {
        await api('PUT', `/staff/products/${product.id}`, {
          ...f, ...rules, claimTypes: finished(), paymentFrequencies: freq, reason: live ? reason : undefined,
          activeFrom: live && from ? new Date(`${from}T00:00:00+03:00`).toISOString() : undefined,
        })
      } else {
        await api('POST', '/staff/products', { ...f, ...rules, claimTypes: finished(), code: f.code || f.name, paymentFrequencies: freq })
      }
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
        <h2 id="add-title">{product ? `Change ${product.name}` : 'Add product'}</h2>
        {live && <p className="note">Clients can see this product, so the change goes to a compliance officer and applies from the date you choose.</p>}
        <label>Name<input value={f.name} maxLength={80} onChange={(e) => setF({ ...f, name: e.target.value })} autoFocus /></label>
        {!product && <label>Short code<input value={f.code} maxLength={40} placeholder="e.g. motor-comp" onChange={(e) => setF({ ...f, code: e.target.value })} /></label>}
        <label>One line for lists<input value={f.summary} maxLength={120} onChange={(e) => setF({ ...f, summary: e.target.value })} /></label>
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
        <fieldset><legend>When instalments are missed (days)</legend>
          <label className="inline">Grace <input type="number" min={0} max={180} value={rules.graceDays} onChange={(e) => setRules({ ...rules, graceDays: Number(e.target.value) })} /></label>
          <label className="inline">Paused for <input type="number" min={0} max={365} value={rules.pauseDays} onChange={(e) => setRules({ ...rules, pauseDays: Number(e.target.value) })} /></label>
          <label className="inline">Cancel after <input type="number" min={0} max={730} value={rules.cancelAfterDays} onChange={(e) => setRules({ ...rules, cancelAfterDays: Number(e.target.value) })} /></label>
        </fieldset>
        <ClaimTypesEditor types={types} onChange={setTypes} />
        {live && <>
          <label>Why it changes (the compliance officer reads this)<textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} /></label>
          <label>Applies from (empty: as soon as it is approved)<input type="date" value={from} onChange={(e) => setFrom(e.target.value)} /></label>
        </>}
        {error && <p className="error" role="alert">{error.message}</p>}
        <div className="actions"><button className="secondary" onClick={onClose}>Cancel</button>
          <button className="primary" onClick={save} disabled={busy || !f.name.trim() || freq.length === 0 || !typesOk || (live && !reason.trim())}>
            {!product ? 'Add product' : live ? 'Send for approval' : 'Save'}</button></div>
      </div>
    </div>
  )
}
