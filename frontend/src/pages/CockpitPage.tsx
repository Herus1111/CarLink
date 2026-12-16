import { useLiveState } from '../useLiveState'
import { ConnectionStatus } from './DispatchPage'

// Placeholder for stage 1. Speed, fuel and the emergency button come in stage 2.
export default function CockpitPage() {
  const { state, connected } = useLiveState()

  return (
    <div className="cockpit">
      <header className="topbar">
        <span className="brand">CarLink Cockpit</span>
        <ConnectionStatus connected={connected} />
      </header>
      <main className="cockpit-body">
        <p className="label">Position</p>
        <p className="big-value mono">{state ? `${state.car.x}, ${state.car.y}` : '–'}</p>
      </main>
    </div>
  )
}
