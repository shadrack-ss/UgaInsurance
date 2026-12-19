import { useEffect, useMemo, useRef, useState } from 'react'
import { onBeforeIdleSignOut } from '../idle'
import { Link, useParams } from 'react-router'
import { ago, api, ApiError, date, ROLE } from '../api'
import type { CardData, CheckData, Point, Version } from '../api'
import type { StaffMe } from '../auth'
import { Badge } from '../components/Layout'

const TYPES: Record<string, string> = {
  general: 'General', covered: 'What is covered', not_covered: 'What is not covered', limit: 'Limits',
  waiting_period: 'Waiting periods', excess: 'Excess', how_to_claim: 'How to claim', rights: 'Your rights',
}
const TONES: Record<string, string> = { covered: 'Covered', not_covered: 'Not covered', waiting: 'Waiting', limit: 'Limit', note: 'Note' }
const STATUS: Record<string, string> = { draft: 'draft', in_review: 'in review', approved: 'approved', published: 'published', retired: 'retired' }

const savedText = (iso: string | null) => {
  const a = ago(iso)
  return !a ? 'not saved yet' : a === 'just now' ? 'saved just now' : `saved ${a} ago`
}

const words = (c: CardData) => [c.body, c.example ?? '', ...c.points.flatMap((p) => [p.label, p.text])]
  .join(' ').trim().split(/\s+/).filter(Boolean).length

/** One content version: the editor's card editor, compliance's review, or a read-only view. */
export function VersionPage({ me }: { me: StaffMe }) {
  const { id } = useParams()
  const [v, setV] = useState<Version | null>(null)
  const [error, setError] = useState<string | null>(null)
  const load = () => api<Version>('GET', `/staff/versions/${id}`).then(setV).catch((e: ApiError) => setError(e.message))
  useEffect(() => { void load() }, [id]) // eslint-disable-line react-hooks/exhaustive-deps

  if (error) return <p className="error" role="alert">{error}</p>
  if (!v) return <p className="muted">Loading…</p>
  if (v.status === 'draft' && me.role === 'content_editor') return <Editor v={v} onChange={setV} />
  if (v.status === 'in_review' && me.role === 'compliance_officer') return <Review v={v} me={me} onChange={setV} />
  return <ReadOnly v={v} />
}

// ---------------- Figma 47 · Card editor ----------------

function Editor({ v, onChange }: { v: Version; onChange: (v: Version) => void }) {
  const [cards, setCards] = useState<CardData[]>(v.cards)
  const [meta, setMeta] = useState({ title: v.title, policyWording: v.policyWording ?? '', threePoints: [...v.threePoints, '', '', ''].slice(0, 3) })
  const [sel, setSel] = useState<number | 'meta'>(v.cards.length ? 0 : 'meta')
  const [dirty, setDirty] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<ApiError | null>(null)
  const [saved, setSaved] = useState(v.updatedAt)

  const edit = (i: number, patch: Partial<CardData>) => {
    setCards(cards.map((c, j) => (j === i ? { ...c, ...patch } : c)))
    setDirty(true)
  }

  async function save(): Promise<Version | null> {
    setBusy(true)
    setError(null)
    try {
      await api('PUT', `/staff/versions/${v.id}`, { ...meta, threePoints: meta.threePoints.filter((p) => p.trim()) })
      const next = await api<Version>('PUT', `/staff/versions/${v.id}/cards`, cards.map(({ id: _id, position: _p, words: _w, ...c }) => c))
      setCards(next.cards)
      setDirty(false)
      setSaved(new Date().toISOString())
      onChange(next)
      return next
    } catch (e) {
      setError(e as ApiError)
      return null
    } finally {
      setBusy(false)
    }
  }

  async function submit() {
    if (dirty && !(await save())) return
    setBusy(true)
    try {
      onChange(await api<Version>('POST', `/staff/versions/${v.id}/submit`))
    } catch (e) {
      setError(e as ApiError)
    } finally {
      setBusy(false)
    }
  }

  // Save the draft before an idle sign-out (Figma 100)
  const saveRef = useRef(save)
  const dirtyRef = useRef(dirty)
  useEffect(() => {
    saveRef.current = save
    dirtyRef.current = dirty
  })
  useEffect(() => onBeforeIdleSignOut(async () => {
    if (!dirtyRef.current) return null
    return (await saveRef.current()) ? `${v.productName}, version ${v.versionNo}` : null
  }), [v.productName, v.versionNo])

  const addCard = () => {
    const keyFact = true
    setCards([...cards, { type: 'general', eyebrow: null, title: 'New card', body: '', points: [], example: null, clauseRef: null, keyFact, critical: false, check: null }])
    setSel(cards.length)
    setDirty(true)
  }
  const move = (i: number, d: -1 | 1) => {
    const j = i + d
    if (j < 0 || j >= cards.length) return
    const next = [...cards];
    [next[i], next[j]] = [next[j], next[i]]
    setCards(next)
    setSel(j)
    setDirty(true)
  }
  const remove = (i: number) => {
    setCards(cards.filter((_, j) => j !== i))
    setSel(cards.length > 1 ? Math.max(0, i - 1) : 'meta')
    setDirty(true)
  }

  const key = cards.map((c, i) => ({ c, i })).filter(({ c }) => c.keyFact)
  const detail = cards.map((c, i) => ({ c, i })).filter(({ c }) => !c.keyFact)
  const card = typeof sel === 'number' ? cards[sel] : null
  return (
    <div className="stack">
      <header className="page-head">
        <div>
          <h1>Card editor</h1>
          <p className="muted">{v.productName} · version {v.versionNo} draft · {dirty ? 'not saved yet' : savedText(saved)}</p>
        </div>
        <div className="head-actions">
          <button className="secondary" onClick={save} disabled={busy || !dirty}>Save</button>
          <button className="primary" onClick={submit} disabled={busy}>Submit for review</button>
        </div>
      </header>
      {v.reviewNote && (
        <div className="banner warn"><strong>Sent back by {v.sentBackBy?.name}:</strong> {v.reviewNote}</div>
      )}
      {error && <p className="error" role="alert">{error.message}</p>}
      <div className="editor">
        <aside className="panel-card cards-list">
          <div className="pill-note"><strong>{key.length} key facts + {detail.length} detail cards</strong>
            <span>About {v.minutesToRead} min to read · {cards.filter((c) => c.check).length} checks</span></div>
          <button className={sel === 'meta' ? 'card-item on' : 'card-item'} onClick={() => setSel('meta')}>Title, wording and three points</button>
          <p className="eyebrow">Key facts</p>
          {key.map(({ c, i }) => <CardItem key={i} c={c} n={i + 1} on={sel === i} onClick={() => setSel(i)} />)}
          <p className="eyebrow">More detail (optional)</p>
          {detail.map(({ c, i }) => <CardItem key={i} c={c} n={i + 1} on={sel === i} onClick={() => setSel(i)} />)}
          <button className="link" onClick={addCard}>+ Add a card</button>
          <Checklist v={v} />
        </aside>

        <section className="panel-card form">
          {sel === 'meta' || !card ? (
            <>
              <label>Title clients see<input value={meta.title} onChange={(e) => { setMeta({ ...meta, title: e.target.value }); setDirty(true) }} /></label>
              <p className="eyebrow">Three points to remember (finish screen)</p>
              {meta.threePoints.map((p, i) => (
                <input key={i} value={p} placeholder={`Point ${i + 1}`} onChange={(e) => {
                  const tp = [...meta.threePoints]; tp[i] = e.target.value; setMeta({ ...meta, threePoints: tp }); setDirty(true)
                }} />
              ))}
              <label>Full policy wording<textarea rows={10} value={meta.policyWording}
                onChange={(e) => { setMeta({ ...meta, policyWording: e.target.value }); setDirty(true) }} /></label>
            </>
          ) : (
            <CardForm c={card} n={(sel as number) + 1} onEdit={(patch) => edit(sel as number, patch)}
              onMove={(d) => move(sel as number, d)} onRemove={() => remove(sel as number)} />
          )}
        </section>

        <aside className="preview-wrap">
          <p className="eyebrow">Preview on a phone</p>
          {card ? <PhoneCard c={card} /> : <div className="phone"><p className="muted">Pick a card to preview it.</p></div>}
          <p className="small">Clients see this card only after compliance approves version {v.versionNo}.</p>
        </aside>
      </div>
    </div>
  )
}

function CardItem({ c, n, on, onClick }: { c: CardData; n: number; on: boolean; onClick: () => void }) {
  const long = words(c) > 60
  return (
    <button className={on ? 'card-item on' : 'card-item'} onClick={onClick}>
      <span className={`dot ${long ? 'bad' : c.critical ? 'crit' : ''}`} aria-hidden="true" />
      {n} · {c.title || 'Untitled'}{long && <span className="sr-only"> (too long)</span>}
    </button>
  )
}

function CardForm({ c, n, onEdit, onMove, onRemove }: {
  c: CardData; n: number; onEdit: (p: Partial<CardData>) => void; onMove: (d: -1 | 1) => void; onRemove: () => void
}) {
  const count = words(c)
  const setPoint = (i: number, p: Partial<Point>) => onEdit({ points: c.points.map((x, j) => (j === i ? { ...x, ...p } : x)) })
  const check: CheckData = c.check ?? { question: '', options: ['', ''], correctIndex: 0, explanation: '' }
  const setCheck = (p: Partial<CheckData>) => onEdit({ check: { ...check, ...p } })
  return (
    <>
      <div className="row2">
        <label>Eyebrow<input value={c.eyebrow ?? ''} placeholder="e.g. PART C · MATERNITY" onChange={(e) => onEdit({ eyebrow: e.target.value })} /></label>
        <label>Card type
          <select value={c.type} onChange={(e) => onEdit({ type: e.target.value })}>
            {Object.entries(TYPES).map(([k, t]) => <option key={k} value={k}>{t}</option>)}
          </select>
        </label>
      </div>
      <div className="row2">
        <label>Section
          <select value={c.keyFact ? 'key' : 'detail'} onChange={(e) => onEdit({ keyFact: e.target.value === 'key', critical: e.target.value === 'key' && c.critical })}>
            <option value="key">Key facts (everyone reads this)</option><option value="detail">More detail (optional)</option>
          </select>
        </label>
        <label>Source clauses<input value={c.clauseRef ?? ''} placeholder="e.g. Clause 4.2, 4.4" onChange={(e) => onEdit({ clauseRef: e.target.value })} /></label>
      </div>
      <label>Headline <span className="count">{c.title.length} / 60</span>
        <input value={c.title} maxLength={60} onChange={(e) => onEdit({ title: e.target.value })} /></label>
      <label>Text<textarea rows={3} value={c.body} onChange={(e) => onEdit({ body: e.target.value })} /></label>
      <p className="eyebrow">Points</p>
      {c.points.map((p, i) => (
        <div className="point-row" key={i}>
          <select className={`tone ${p.tone}`} value={p.tone} onChange={(e) => setPoint(i, { tone: e.target.value })} aria-label="Tone">
            {Object.entries(TONES).map(([k, t]) => <option key={k} value={k}>{t}</option>)}
          </select>
          <input value={p.label} placeholder="Label" onChange={(e) => setPoint(i, { label: e.target.value })} aria-label="Point label" />
          <input value={p.text} placeholder="What it means" onChange={(e) => setPoint(i, { text: e.target.value })} aria-label="Point text" />
          <button className="link" onClick={() => onEdit({ points: c.points.filter((_, j) => j !== i) })} aria-label="Remove point">✕</button>
        </div>
      ))}
      <button className="link" onClick={() => onEdit({ points: [...c.points, { tone: 'covered', label: '', text: '' }] })}>+ Add a point</button>
      <label>Example<textarea rows={2} value={c.example ?? ''} onChange={(e) => onEdit({ example: e.target.value })} /></label>
      <p className={count > 60 ? 'error' : 'small'}>{count} of 60 words</p>

      <div className="check-box">
        <label className="inline between"><strong>Comprehension check on this card</strong>
          <input type="checkbox" checked={c.critical} disabled={!c.keyFact}
            onChange={(e) => onEdit({ critical: e.target.checked, check: e.target.checked ? check : null })} /></label>
        {c.critical && (
          <>
            <input value={check.question} placeholder="Question" onChange={(e) => setCheck({ question: e.target.value })} aria-label="Question" />
            {check.options.map((o, i) => (
              <div className="option-row" key={i}>
                <input type="radio" name={`right-${n}`} checked={check.correctIndex === i} onChange={() => setCheck({ correctIndex: i })} aria-label={`Answer ${i + 1} is right`} />
                <input value={o} placeholder={`Answer ${i + 1}`} onChange={(e) => setCheck({ options: check.options.map((x, j) => (j === i ? e.target.value : x)) })} />
              </div>
            ))}
            {check.options.length < 3 && <button className="link" onClick={() => setCheck({ options: [...check.options, ''] })}>+ Third answer</button>}
            <input value={check.explanation} placeholder="Shown after a wrong answer" onChange={(e) => setCheck({ explanation: e.target.value })} aria-label="Explanation" />
          </>
        )}
      </div>
      <div className="actions left">
        <button className="secondary" onClick={() => onMove(-1)}>Move up</button>
        <button className="secondary" onClick={() => onMove(1)}>Move down</button>
        <button className="secondary danger" onClick={onRemove}>Remove card</button>
      </div>
    </>
  )
}

function PhoneCard({ c }: { c: CardData }) {
  return (
    <div className="phone">
      {c.eyebrow && <p className="phone-eyebrow">{c.eyebrow}</p>}
      <h3 className="phone-title">{c.title}</h3>
      {c.body && <p>{c.body}</p>}
      {c.points.map((p, i) => (
        <div className="phone-point" key={i}><span className={`dot ${p.tone}`} aria-hidden="true" />
          <div><strong>{p.label}</strong><span>{p.text}</span></div></div>
      ))}
      {c.example && <div className="phone-example">{c.example}</div>}
      {c.clauseRef && <p className="small">From policy {c.clauseRef}</p>}
    </div>
  )
}

// ---------------- Figma 15 · Review before publishing ----------------

function Review({ v, me, onChange }: { v: Version; me: StaffMe; onChange: (v: Version) => void }) {
  const [error, setError] = useState<string | null>(null)
  const [sending, setSending] = useState(false)
  const open = v.flags.filter((f) => f.status === 'open')
  const own = v.createdBy?.id === me.id || v.submittedBy?.id === me.id
  const blocking = v.checklist.filter((i) => !i.ok)

  const act = async (fn: () => Promise<Version>) => {
    setError(null)
    try { onChange(await fn()) } catch (e) { setError((e as ApiError).message) }
  }
  const resolve = (flagId: string, resolution: string) =>
    act(() => api<Version>('POST', `/staff/versions/${v.id}/flags/${flagId}/resolve`, { resolution }))

  return (
    <div className="stack">
      <header className="page-head">
        <div>
          <p className="crumb"><Link to="/content">Content</Link> › {v.productName}</p>
          <h1>Review version {v.versionNo} before publishing</h1>
          <p className="muted">Submitted by {v.submittedBy?.name}, {ROLE(v.submittedBy?.role ?? '').toLowerCase()} · {v.cards.length} cards, {v.checks} checks · English</p>
        </div>
        <div className="head-actions">
          <button className="secondary" onClick={() => setSending(true)} disabled={own}>Return to editor</button>
          <button className="primary" disabled={own || blocking.length > 0}
            onClick={() => act(() => api<Version>('POST', `/staff/versions/${v.id}/approve`, {}))}>
            {open.length ? `🔒 Publish · resolve ${open.length} flag${open.length === 1 ? '' : 's'} first`
              : blocking.length ? '🔒 Publish · finish the checklist' : 'Publish'}
          </button>
        </div>
      </header>
      {own && <div className="banner warn">You wrote or submitted this version, so another compliance officer must review it.</div>}
      {!own && (
        <label className="inline panel-card plain-review">
          <input type="checkbox" checked={v.checklist.find((i) => i.key === 'plain_language')?.ok ?? false}
            onChange={(e) => act(() => api<Version>('POST', `/staff/versions/${v.id}/plain-language-review`, { done: e.target.checked }))} />
          I have read every card and each one is in plain language a client will understand (NFR-U-01)
        </label>
      )}
      {error && <p className="error" role="alert">{error}</p>}
      {v.flags.length > 0 && (
        <div className="banner warn">
          <strong>{v.flags.length} conflict flag{v.flags.length === 1 ? '' : 's'} · {open.length} still open</strong>
          <span>These terms appear on both a “covered” card and a “not covered” card of this product. Each flag must be resolved before the version can be published.</span>
        </div>
      )}
      <div className="review">
        <div className="stack">
          {v.flags.map((f) => f.status === 'open' ? (
            <section className="panel-card flag open" key={f.id}>
              <div className="between"><h3>“{f.term}”</h3><Badge tone="waiting">Open</Badge></div>
              <div className="sides">
                <div className="side covered"><p className="eyebrow">✓ Covered</p><p className="small">Card {f.covered.position} · {f.covered.title}</p><p>{f.covered.text}</p></div>
                <div className="side not"><p className="eyebrow">✕ Not covered</p><p className="small">Card {f.notCovered.position} · {f.notCovered.title}</p><p>{f.notCovered.text}</p></div>
              </div>
              {!own && <div className="actions left">
                <button className="secondary" onClick={() => resolve(f.id, 'keep_covered')}>Keep as covered</button>
                <button className="secondary" onClick={() => resolve(f.id, 'keep_not_covered')}>Keep as not covered</button>
                <button className="primary" onClick={() => setSending(true)}>Send back with a note</button>
              </div>}
            </section>
          ) : (
            <section className="panel-card flag" key={f.id}>
              <div className="between"><h3>✓ “{f.term}”</h3><Badge tone="live">Resolved</Badge></div>
              <p className="small">Resolved by {f.resolvedBy?.name}, {date(f.resolvedAt)} · {f.resolution === 'keep_covered' ? 'kept as covered' : 'kept as not covered'}{f.note ? `; ${f.note}` : ''}</p>
            </section>
          ))}
          <section className="panel-card">
            <h3>Cards in this version</h3>
            <div className="card-grid">{v.cards.map((c) => <PhoneCard key={c.id} c={c} />)}</div>
          </section>
        </div>
        <aside className="stack">
          <Checklist v={v} />
          <History v={v} />
        </aside>
      </div>
      {sending && <SendBack v={v} onClose={() => setSending(false)} onDone={(n) => { setSending(false); onChange(n) }} />}
    </div>
  )
}

function SendBack({ v, onClose, onDone }: { v: Version; onClose: () => void; onDone: (v: Version) => void }) {
  const [note, setNote] = useState('')
  const [error, setError] = useState<string | null>(null)
  return (
    <div className="modal-back" role="dialog" aria-modal="true" aria-labelledby="sb-title">
      <div className="modal">
        <h2 id="sb-title">Send back to the editor</h2>
        <label>What should change?<textarea rows={4} value={note} onChange={(e) => setNote(e.target.value)} autoFocus /></label>
        {error && <p className="error" role="alert">{error}</p>}
        <div className="actions"><button className="secondary" onClick={onClose}>Cancel</button>
          <button className="primary" disabled={!note.trim()} onClick={async () => {
            try { onDone(await api<Version>('POST', `/staff/versions/${v.id}/send-back`, { note })) } catch (e) { setError((e as ApiError).message) }
          }}>Send back</button></div>
      </div>
    </div>
  )
}

function Checklist({ v }: { v: Version }) {
  return (
    <section className="panel-card">
      <h3>Checklist before publishing</h3>
      <ul className="checklist">
        {v.checklist.map((i) => (
          <li key={i.key} className={i.ok ? 'ok' : 'bad'}><span aria-hidden="true">{i.ok ? '✓' : '✕'}</span>
            <div>{i.label}{i.detail && <span className="sub">{i.detail}</span>}</div></li>
        ))}
      </ul>
    </section>
  )
}

function History({ v }: { v: Version }) {
  const rows = useMemo(() => v.history, [v.history])
  return (
    <section className="panel-card">
      <h3>Version history</h3>
      <ul className="plain">
        <li>v{v.versionNo} · {STATUS[v.status]}{v.submittedAt ? ` ${date(v.submittedAt)}` : ''}</li>
        {rows.map((h) => <li key={h.id}>v{h.versionNo} · {STATUS[h.status]}{h.publishedAt ? ` ${date(h.publishedAt)}` : ''}</li>)}
      </ul>
      <p className="small">Published versions are read-only, so every past confirmation can be shown exactly as the client saw it.</p>
    </section>
  )
}

function ReadOnly({ v }: { v: Version }) {
  return (
    <div className="stack">
      <header className="page-head">
        <div>
          <p className="crumb"><Link to="/content">Content</Link> › {v.productName}</p>
          <h1>{v.title} · version {v.versionNo}</h1>
          <p className="muted">
            {v.status === 'published' ? `Live since ${date(v.publishedAt)} · approved by ${v.approvedBy?.name}` : `This version is ${STATUS[v.status]}`}
            {v.status === 'approved' && v.publishAt ? ` · publishes ${date(v.publishAt)}` : ''}
          </p>
        </div>
      </header>
      <div className="review">
        <section className="panel-card"><div className="card-grid">{v.cards.map((c) => <PhoneCard key={c.id} c={c} />)}</div></section>
        <aside className="stack"><Checklist v={v} /><History v={v} /></aside>
      </div>
    </div>
  )
}
