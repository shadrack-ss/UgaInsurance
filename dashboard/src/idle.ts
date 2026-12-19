/**
 * Staff sessions end after 15 minutes without activity, with drafts saved first (SDD 5.2.1 iv;
 * Figma 100). Screens with unsaved work register a saver; the 12-hour limit is the identity
 * provider's session limit, which ends the session when the token can no longer be renewed.
 */
export const IDLE_LIMIT_MS = 15 * 60 * 1000
const FLAG = 'ugi.signed-out-idle'

type Saver = () => Promise<string | null>
const savers = new Set<Saver>()

/** A screen with unsaved work: the saver saves it and says what it saved, e.g. "Motor Third Party, version 2". */
export function onBeforeIdleSignOut(saver: Saver): () => void {
  savers.add(saver)
  return () => savers.delete(saver)
}

export function watchIdle(signOut: () => void): () => void {
  let last = Date.now()
  let fired = false
  const activity = () => { last = Date.now() }
  const events = ['mousemove', 'mousedown', 'keydown', 'scroll', 'touchstart'] as const
  events.forEach((e) => window.addEventListener(e, activity, { passive: true }))
  const timer = window.setInterval(async () => {
    if (fired || Date.now() - last < IDLE_LIMIT_MS) return
    fired = true
    const saved: string[] = []
    for (const save of savers) {
      try {
        const what = await save()
        if (what) saved.push(what)
      } catch {
        // a failed save must not keep the session open
      }
    }
    sessionStorage.setItem(FLAG, JSON.stringify({ saved }))
    signOut()
  }, 15_000)
  return () => {
    window.clearInterval(timer)
    events.forEach((e) => window.removeEventListener(e, activity))
  }
}

/** After an idle sign-out: what was saved, once; null when the last sign-out was not for inactivity. */
export function takeIdleSignOut(): { saved: string[] } | null {
  const raw = sessionStorage.getItem(FLAG)
  if (!raw) return null
  sessionStorage.removeItem(FLAG)
  return JSON.parse(raw) as { saved: string[] }
}
