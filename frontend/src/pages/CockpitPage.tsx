import { useState } from 'react'
import Dial from '../components/Dial'
import ThemeSelect from '../components/ThemeSelect'
import { useTheme } from '../theme'
import { useLiveState } from '../useLiveState'
import { ConnectionStatus } from './DispatchPage'
import type { EmergencyStatus } from '../types'

const HELP_TEXT: Record<EmergencyStatus, string> = {
  DISPATCHING: 'Calling for help…',
  EN_ROUTE: 'Ambulance on the way',
  ARRIVED: 'Ambulance has arrived',
  NO_ROUTE: 'No route to the car found',
}

async function post(path: string) {
  await fetch(path, { method: 'POST' })
}

export default function CockpitPage() {
  const { state, connected } = useLiveState()
  const [busy, setBusy] = useState(false)
  const [theme, setTheme] = useTheme()

  const emergency = state?.emergency ?? null
  const telemetry = state?.telemetry

  // The server answers /api/emergency only after the routes are found, so the button waits
  async function press(path: string) {
    setBusy(true)
    try {
      await post(path)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className={emergency ? 'cockpit alert' : 'cockpit'}>
      <header className="topbar">
        <span className="brand">CarLink Cockpit</span>
        <ConnectionStatus connected={connected} />
      </header>

      <div className="cockpit-theme">
        <ThemeSelect theme={theme} onChange={setTheme} />
      </div>

      <main className="cockpit-body">
        <section className="cluster">
          <div className="speedometer">
            <Dial value={telemetry?.speedKmh} max={120} step={20} unit="km/h" />
          </div>
          <div className="tachometer">
            <Dial value={telemetry?.rpm} max={6000} step={1000} scaleDivisor={1000} unit="rpm" />
          </div>

          <div className="drive-info">
            {/* The car only drives or stands after a crash, so there are just two gears */}
            <p className="gear">
              <span className={emergency ? 'on' : ''}>P</span>
              <span className={emergency ? '' : 'on'}>D</span>
            </p>
            <p className={emergency ? 'telltale on' : 'telltale'}>SOS</p>

            <p className="label fuel-label">
              Fuel <span className="mono">{telemetry ? `${telemetry.fuelPercent.toFixed(1)} %` : '–'}</span>
            </p>
            <div className="fuel-bar">
              <div style={{ width: `${telemetry?.fuelPercent ?? 0}%` }} />
            </div>
            <p className="range muted mono">Range {telemetry?.rangeKm ?? '–'} km</p>
          </div>
        </section>

        {emergency && (
          <section className="help">
            <p className="label">eCall sent</p>
            <p className="help-text">{HELP_TEXT[emergency.status]}</p>
          </section>
        )}
      </main>

      <footer className="actions">
        <button className="btn danger" disabled={busy || !connected || emergency !== null} onClick={() => press('/api/emergency')}>
          Simulate emergency
        </button>
        <button className="btn" disabled={busy || !connected} onClick={() => press('/api/reset')}>
          Reset
        </button>
      </footer>
    </div>
  )
}
