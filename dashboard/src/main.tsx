/**
 * Starts the staff dashboard. All the work is in `App.tsx`: sign-in through the insurer's identity
 * provider, then the pages for the person's role.
 */
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import App from './App.tsx'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
