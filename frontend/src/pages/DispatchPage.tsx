import { useEffect, useState } from 'react'
import CityCanvas from '../components/CityCanvas'
import ThemeSelect from '../components/ThemeSelect'
import { useTheme } from '../theme'
import { useLiveState } from '../useLiveState'
import type { Algorithm, Ambulance, Emergency, StateMessage, Vehicle } from '../types'

export default function DispatchPage() {
  const { map, state, connected } = useLiveState()
  const [theme, setTheme] = useTheme()

  return (
    <div className="dispatch">
      <header className="topbar">
        <span className="brand">CarLink Dispatch</span>
        <div className="topbar-right">
          <ThemeSelect theme={theme} onChange={setTheme} />
          <ConnectionStatus connected={connected} />
        </div>
      </header>

      <main className="dispatch-body">
        <section className="map-panel">
          {map ? <CityCanvas map={map} state={state} theme={theme} /> : <p className="muted">Waiting for the city map…</p>}
        </section>

        <aside className="side-panel">
          {state && <AlgorithmSelect state={state} />}
          {state && <TrafficSlider count={state.trafficCount} />}
          <p className="hint muted">Click a road on the map to block it. Click again to open it.</p>
          {state?.emergency && <EmergencyPanel emergency={state.emergency} />}
          <h2 className="section-title">Fleet</h2>
          <ul className="fleet">
            {state && <FleetRow name="Car" vehicle={state.car} status={state.emergency ? 'Stopped' : 'Driving'} />}
            {state?.ambulances.map((ambulance, index) => (
              <FleetRow key={ambulance.id} name={`Ambulance ${index + 1}`} vehicle={ambulance} status={ambulanceText(ambulance)} />
            ))}
          </ul>
        </aside>
      </main>
    </div>
  )
}

const AMBULANCE_TEXT = { PATROLLING: 'Patrolling', RESPONDING: 'Responding', ARRIVED: 'Arrived' }

function ambulanceText(ambulance: Ambulance) {
  return AMBULANCE_TEXT[ambulance.status]
}

const ALGORITHMS: Record<Algorithm, string> = {
  BFS: 'BFS',
  DFS: 'DFS',
  A_STAR: 'A*',
  A_STAR_TRAFFIC: 'A* (traffic-aware)',
}

/** The choice is kept on the server, because the emergency is started from the phone. */
function AlgorithmSelect({ state }: { state: StateMessage }) {
  return (
    <label className="algorithm">
      <span className="section-title">Algorithm</span>
      <select
        value={state.algorithm}
        disabled={state.emergency !== null}
        onChange={(e) => fetch(`/api/algorithm?name=${e.target.value}`, { method: 'POST' })}
      >
        {Object.entries(ALGORITHMS).map(([value, label]) => (
          <option key={value} value={value}>
            {label}
          </option>
        ))}
      </select>
    </label>
  )
}

const MAX_TRAFFIC = 50 // same as in Simulation.kt

/** The number of other cars. While dragging, the slider shows its own value, not the older one from the server. */
function TrafficSlider({ count }: { count: number }) {
  const [dragged, setDragged] = useState<number | null>(null)
  const shown = dragged ?? count

  useEffect(() => {
    if (dragged === count) setDragged(null) // the server has caught up
  }, [dragged, count])

  function change(value: number) {
    setDragged(value)
    fetch(`/api/traffic?count=${value}`, { method: 'POST' })
  }

  return (
    <label className="traffic">
      <span className="section-title">
        Traffic <span className="traffic-count mono">{shown}</span>
      </span>
      <input type="range" min={0} max={MAX_TRAFFIC} value={shown} onChange={(e) => change(Number(e.target.value))} />
    </label>
  )
}

/** The eCall data and the result of the route search for both ambulances. */
function EmergencyPanel({ emergency }: { emergency: Emergency }) {
  const eCall = emergency.ecall
  const time = new Date(eCall.time).toLocaleTimeString('en-GB')
  return (
    <section className="emergency-panel">
      <h2 className="section-title emergency-title">eCall received</h2>
      <dl className="ecall">
        <dt>Position</dt>
        <dd className="mono">{eCall.x}, {eCall.y}</dd>
        <dt>Time</dt>
        <dd className="mono">{time}</dd>
        <dt>Speed before stop</dt>
        <dd className="mono">{eCall.speedBeforeStopKmh} km/h</dd>
        <dt>Passengers</dt>
        <dd className="mono">{eCall.passengers}</dd>
      </dl>

      <h2 className="section-title">Routes ({emergency.algorithm})</h2>
      {emergency.status === 'DISPATCHING' && <p className="muted">Searching…</p>}
      <ul className="fleet">
        {emergency.candidates.map((c, index) => (
          <li key={c.ambulanceId} className={c.ambulanceId === emergency.assignedAmbulanceId ? 'chosen' : ''}>
            <span>Ambulance {index + 1}</span>
            <span className="muted">{c.ambulanceId === emergency.assignedAmbulanceId ? 'Dispatched' : ''}</span>
            <span className="muted mono">
              {c.pathLength === null ? 'no route' : `${c.pathLength} ${c.pathLength === 1 ? 'cell' : 'cells'}`}
              {c.cost !== null && c.cost !== c.pathLength && ` · cost ${c.cost}`}
              {` · ${c.visited} visited · ${c.timeMs.toFixed(2)} ms`}
            </span>
          </li>
        ))}
      </ul>
      {emergency.status === 'NO_ROUTE' && (
        <p className="error-text">{emergency.error ?? 'No route to the car. Open a roadblock to try again.'}</p>
      )}
      {emergency.reroutes > 0 && <p className="muted">Route recalculated on the way: {emergency.reroutes}×</p>}
      {emergency.driveSeconds !== null && (
        <p className="muted">Ambulance has arrived after {emergency.driveSeconds.toFixed(1)} s of driving.</p>
      )}
    </section>
  )
}

function FleetRow({ name, vehicle, status }: { name: string; vehicle: Vehicle; status: string }) {
  return (
    <li>
      <span>{name}</span>
      <span className="muted">{status}</span>
      <span className="muted mono">
        {vehicle.cellX}, {vehicle.cellY}
      </span>
    </li>
  )
}

export function ConnectionStatus({ connected }: { connected: boolean }) {
  return (
    <span className={connected ? 'status live' : 'status'}>
      <span className="status-dot" />
      {connected ? 'Live' : 'Offline'}
    </span>
  )
}
