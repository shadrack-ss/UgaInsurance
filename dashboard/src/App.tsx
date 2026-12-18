import { useEffect, useState } from 'react'
import './App.css'

type ApiState = 'checking' | 'up' | 'down'

/** Day 1 shell: shows whether the dashboard can reach the API. Screens arrive from Day 2. */
export default function App() {
  const [api, setApi] = useState<ApiState>('checking')

  useEffect(() => {
    fetch('/actuator/health')
      .then((r) => r.json())
      .then((body: { status?: string }) => setApi(body.status === 'UP' ? 'up' : 'down'))
      .catch(() => setApi('down'))
  }, [])

  return (
    <main className="shell">
      <h1>UgaInsurance</h1>
      <p className="subtitle">Staff dashboard</p>
      <p className={`api api-${api}`} role="status">
        API: {api === 'checking' ? 'checking…' : api === 'up' ? 'connected' : 'not reachable'}
      </p>
    </main>
  )
}
