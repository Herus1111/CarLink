import { useEffect, useRef } from 'react'
import type { MapMessage, StateMessage, Vehicle } from '../types'

const CELL = 32 // size of one grid cell in CSS pixels

const COLORS = {
  background: '#070b14',
  building: '#111a2e',
  buildingEdge: '#24324f',
  laneMark: 'rgba(255, 255, 255, 0.07)',
  accent: '#3d8bff',
  white: '#ffffff',
  ink: '#070b14',
  emergency: '#e5484d',
  route: '#3d8bff',
}

/** A vehicle glides from one cell to the next instead of jumping. */
interface Motion {
  fromX: number
  fromY: number
  toX: number
  toY: number
  start: number
  duration: number
}

interface Props {
  map: MapMessage
  state: StateMessage | null
}

export default function CityCanvas({ map, state }: Props) {
  const canvasRef = useRef<HTMLCanvasElement>(null)
  const motions = useRef(new Map<string, Motion>())
  const stateRef = useRef<StateMessage | null>(null)
  stateRef.current = state

  // Every new state from the server starts a new glide for vehicles that moved
  useEffect(() => {
    if (!state) return
    const now = performance.now()
    for (const vehicle of [state.car, ...state.ambulances]) {
      const old = motions.current.get(vehicle.id)
      if (!old) {
        motions.current.set(vehicle.id, still(vehicle, now))
        continue
      }
      if (old.toX === vehicle.x && old.toY === vehicle.y) continue

      const current = positionAt(old, now)
      // A slow vehicle moves less often, so it gets more time for the glide
      const duration = Math.min(Math.max(now - old.start, 200), 1500)
      motions.current.set(vehicle.id, {
        fromX: current.x,
        fromY: current.y,
        toX: vehicle.x,
        toY: vehicle.y,
        start: now,
        duration,
      })
    }
  }, [state])

  // Redraw on every animation frame
  useEffect(() => {
    const canvas = canvasRef.current
    if (!canvas) return
    const ctx = canvas.getContext('2d')
    if (!ctx) return

    const scale = window.devicePixelRatio || 1
    canvas.width = map.width * CELL * scale
    canvas.height = map.height * CELL * scale
    ctx.setTransform(scale, 0, 0, scale, 0, 0)

    let frame = 0
    const draw = () => {
      const now = performance.now()
      const current = stateRef.current
      drawCity(ctx, map)
      if (current?.emergency) drawRoute(ctx, current, motions.current)
      for (const [id, motion] of motions.current) {
        const p = positionAt(motion, now)
        if (id === 'car') drawCar(ctx, p.x, p.y, current?.emergency != null, now)
        else {
          const lights = current?.ambulances.find((a) => a.id === id)?.lightsOn ?? false
          drawAmbulance(ctx, p.x, p.y, id.replace('ambulance-', ''), lights, now)
        }
      }
      frame = requestAnimationFrame(draw)
    }
    frame = requestAnimationFrame(draw)
    return () => cancelAnimationFrame(frame)
  }, [map])

  return <canvas ref={canvasRef} className="city-canvas" />
}

function still(vehicle: Vehicle, now: number): Motion {
  return { fromX: vehicle.x, fromY: vehicle.y, toX: vehicle.x, toY: vehicle.y, start: now, duration: 1 }
}

function positionAt(motion: Motion, now: number) {
  const t = Math.min((now - motion.start) / motion.duration, 1)
  return {
    x: motion.fromX + (motion.toX - motion.fromX) * t,
    y: motion.fromY + (motion.toY - motion.fromY) * t,
  }
}

function isRoad(map: MapMessage, x: number, y: number) {
  return y >= 0 && y < map.height && x >= 0 && x < map.width && map.rows[y][x] === '.'
}

function drawCity(ctx: CanvasRenderingContext2D, map: MapMessage) {
  ctx.fillStyle = COLORS.background
  ctx.fillRect(0, 0, map.width * CELL, map.height * CELL)

  // Buildings, with a thin line only where a building touches a road
  ctx.lineWidth = 1
  ctx.strokeStyle = COLORS.buildingEdge
  for (let y = 0; y < map.height; y++) {
    for (let x = 0; x < map.width; x++) {
      if (isRoad(map, x, y)) continue
      const left = x * CELL
      const top = y * CELL
      ctx.fillStyle = COLORS.building
      ctx.fillRect(left, top, CELL, CELL)

      ctx.beginPath()
      if (isRoad(map, x, y - 1)) line(ctx, left, top + 0.5, left + CELL, top + 0.5)
      if (isRoad(map, x, y + 1)) line(ctx, left, top + CELL - 0.5, left + CELL, top + CELL - 0.5)
      if (isRoad(map, x - 1, y)) line(ctx, left + 0.5, top, left + 0.5, top + CELL)
      if (isRoad(map, x + 1, y)) line(ctx, left + CELL - 0.5, top, left + CELL - 0.5, top + CELL)
      ctx.stroke()
    }
  }

  // Dashed lane marks along the middle of every road
  ctx.strokeStyle = COLORS.laneMark
  ctx.setLineDash([4, 6])
  ctx.beginPath()
  for (let y = 0; y < map.height; y++) {
    for (let x = 0; x < map.width; x++) {
      if (!isRoad(map, x, y)) continue
      const cx = x * CELL + CELL / 2
      const cy = y * CELL + CELL / 2
      if (isRoad(map, x + 1, y)) line(ctx, cx, cy, cx + CELL, cy)
      if (isRoad(map, x, y + 1)) line(ctx, cx, cy, cx, cy + CELL)
    }
  }
  ctx.stroke()
  ctx.setLineDash([])
}

function line(ctx: CanvasRenderingContext2D, x1: number, y1: number, x2: number, y2: number) {
  ctx.moveTo(x1, y1)
  ctx.lineTo(x2, y2)
}

/** The highlighted route: from the ambulance along the remaining cells to the car. */
function drawRoute(ctx: CanvasRenderingContext2D, state: StateMessage, motions: Map<string, Motion>) {
  const emergency = state.emergency
  const id = emergency?.assignedAmbulanceId
  if (!emergency || !id || emergency.route.length === 0) return
  const motion = motions.get(id)
  const ambulance = state.ambulances.find((a) => a.id === id)
  if (!motion || !ambulance) return

  const points = [{ x: ambulance.x, y: ambulance.y }, ...emergency.route]
  ctx.beginPath()
  points.forEach((p, i) => {
    const px = p.x * CELL + CELL / 2
    const py = p.y * CELL + CELL / 2
    if (i === 0) ctx.moveTo(px, py)
    else ctx.lineTo(px, py)
  })
  ctx.lineWidth = 5
  ctx.lineCap = 'round'
  ctx.lineJoin = 'round'
  ctx.strokeStyle = COLORS.route
  ctx.globalAlpha = 0.85
  ctx.stroke()
  ctx.globalAlpha = 1
}

function drawCar(ctx: CanvasRenderingContext2D, x: number, y: number, inEmergency: boolean, now: number) {
  const cx = x * CELL + CELL / 2
  const cy = y * CELL + CELL / 2
  if (inEmergency) {
    // A thin red ring that slowly pulses
    const pulse = (now % 1200) / 1200
    ctx.beginPath()
    ctx.arc(cx, cy, CELL * (0.35 + pulse * 0.3), 0, Math.PI * 2)
    ctx.lineWidth = 1.5
    ctx.strokeStyle = COLORS.emergency
    ctx.globalAlpha = 1 - pulse
    ctx.stroke()
    ctx.globalAlpha = 1
  }
  ctx.beginPath()
  ctx.arc(cx, cy, CELL * 0.26, 0, Math.PI * 2)
  ctx.fillStyle = inEmergency ? COLORS.emergency : COLORS.accent
  ctx.fill()
  ctx.lineWidth = 2
  ctx.strokeStyle = COLORS.white
  ctx.stroke()
}

function drawAmbulance(ctx: CanvasRenderingContext2D, x: number, y: number, label: string, lightsOn: boolean, now: number) {
  const size = CELL * 0.56
  const left = x * CELL + (CELL - size) / 2
  const top = y * CELL + (CELL - size) / 2
  if (lightsOn) {
    // Flashing blue light: on for 150 ms, off for 150 ms
    const on = Math.floor(now / 150) % 2 === 0
    if (on) {
      ctx.beginPath()
      ctx.arc(left + size / 2, top + size / 2, CELL * 0.55, 0, Math.PI * 2)
      ctx.fillStyle = 'rgba(61, 139, 255, 0.45)'
      ctx.fill()
    }
  }
  ctx.beginPath()
  ctx.roundRect(left, top, size, size, 3)
  ctx.fillStyle = lightsOn && Math.floor(now / 150) % 2 === 0 ? COLORS.accent : COLORS.white
  ctx.fill()

  ctx.fillStyle = lightsOn && Math.floor(now / 150) % 2 === 0 ? COLORS.white : COLORS.ink
  ctx.font = '600 11px "Outfit Variable", sans-serif'
  ctx.textAlign = 'center'
  ctx.textBaseline = 'middle'
  ctx.fillText(label, left + size / 2, top + size / 2 + 0.5)
}
