import CityCanvas from '../components/CityCanvas'
import { useLiveState } from '../useLiveState'
import type { Ambulance, Emergency, Vehicle } from '../types'

export default function DispatchPage() {
  const { map, state, connected } = useLiveState()

  return (
    <div className="dispatch">
      <header className="topbar">
        <span className="brand">CarLink Dispatch</span>
        <ConnectionStatus connected={connected} />
      </header>

      <main className="dispatch-body">
        <section className="map-panel">
          {map ? <CityCanvas map={map} state={state} /> : <p className="muted">Waiting for the city map…</p>}
        </section>

        <aside className="side-panel">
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
            <span className="muted">{c.pathLength === null ? 'no route' : `${c.pathLength} cells`}</span>
            <span className="muted mono">{c.visited} visited{c.ambulanceId === emergency.assignedAmbulanceId ? ' · dispatched' : ''}</span>
          </li>
        ))}
      </ul>
      {emergency.status === 'NO_ROUTE' && <p className="error-text">{emergency.error ?? 'No route to the car'}</p>}
      {emergency.status === 'ARRIVED' && <p className="muted">Ambulance has arrived.</p>}
    </section>
  )
}

function FleetRow({ name, vehicle, status }: { name: string; vehicle: Vehicle; status: string }) {
  return (
    <li>
      <span>{name}</span>
      <span className="muted">{status}</span>
      <span className="muted mono">
        {vehicle.x}, {vehicle.y}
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
