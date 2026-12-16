import { useState } from 'react'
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

      <main className="cockpit-body">
        <section className="speed">
          <p className="label">Speed</p>
          <p className="speed-value mono">
            {telemetry?.speedKmh ?? '–'}
            <span className="unit">km/h</span>
          </p>
        </section>

        <dl className="gauges">
          <div>
            <dt className="label">RPM</dt>
            <dd className="mono">{telemetry?.rpm ?? '–'}</dd>
          </div>
          <div>
            <dt className="label">Fuel</dt>
            <dd className="mono">{telemetry ? `${telemetry.fuelPercent.toFixed(1)} %` : '–'}</dd>
          </div>
          <div>
            <dt className="label">Range</dt>
            <dd className="mono">{telemetry ? `${telemetry.rangeKm} km` : '–'}</dd>
          </div>
        </dl>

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
