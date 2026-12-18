import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, Link, Route, Routes } from 'react-router'
import '@fontsource-variable/outfit'
import './styles.css'
import DispatchPage from './pages/DispatchPage'
import CockpitPage from './pages/CockpitPage'
import { applyTheme } from './theme'

applyTheme()

function HomePage() {
  return (
    <main className="home">
      <h1>CarLink</h1>
      <nav>
        <Link to="/cockpit">Cockpit</Link>
        <Link to="/dispatch">Dispatch</Link>
      </nav>
    </main>
  )
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <BrowserRouter>
      <Routes>
        <Route path="/" element={<HomePage />} />
        <Route path="/dispatch" element={<DispatchPage />} />
        <Route path="/cockpit" element={<CockpitPage />} />
      </Routes>
    </BrowserRouter>
  </StrictMode>,
)
