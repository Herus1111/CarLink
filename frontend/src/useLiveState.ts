import { useEffect, useState } from 'react'
import type { MapMessage, ServerMessage, StateMessage } from './types'

/**
 * Connects to the backend WebSocket and keeps the latest map and state.
 * Reconnects every 2 seconds if the connection is lost.
 */
export function useLiveState() {
  const [map, setMap] = useState<MapMessage | null>(null)
  const [state, setState] = useState<StateMessage | null>(null)
  const [connected, setConnected] = useState(false)

  useEffect(() => {
    const protocol = window.location.protocol === 'https:' ? 'wss' : 'ws'
    const url = `${protocol}://${window.location.host}/ws`
    let socket: WebSocket
    let retryTimer: number | undefined
    let stopped = false

    function connect() {
      socket = new WebSocket(url)
      socket.onopen = () => setConnected(true)
      socket.onmessage = (event) => {
        const message = JSON.parse(event.data) as ServerMessage
        if (message.type === 'map') setMap(message)
        if (message.type === 'state') setState(message)
      }
      socket.onclose = () => {
        setConnected(false)
        if (!stopped) retryTimer = window.setTimeout(connect, 2000)
      }
    }

    connect()

    return () => {
      stopped = true
      window.clearTimeout(retryTimer)
      socket.close()
    }
  }, [])

  return { map, state, connected }
}
