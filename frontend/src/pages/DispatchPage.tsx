import CityCanvas from '../components/CityCanvas'
import { useLiveState } from '../useLiveState'
import type { Vehicle } from '../types'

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
          <h2 className="section-title">Fleet</h2>
          <ul className="fleet">
            {state && <FleetRow name="Car" vehicle={state.car} status="Driving" />}
            {state?.ambulances.map((ambulance, index) => (
              <FleetRow key={ambulance.id} name={`Ambulance ${index + 1}`} vehicle={ambulance} status="Patrolling" />
            ))}
          </ul>
        </aside>
      </main>
    </div>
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
