import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import App from '@/App'
import './index.css'

/**
 * Entry point: mounts the React app into the #root element of index.html.
 * StrictMode runs extra checks in development (e.g. double-invoking effects to find bugs).
 */
createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
