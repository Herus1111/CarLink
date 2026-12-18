import { useEffect, useRef } from 'react'
import { Interpolator, type Pose } from '../interpolation'
import type { Theme } from '../theme'
import type { MapMessage, StateMessage } from '../types'

const CELL = 32 // size of one grid cell in CSS pixels
const LANE = 0.25 // distance of a lane from the middle of the road, in cells
const TURN_RADIUS = 10 // rounded corners of the highlighted route, in pixels

/** Reads the colours of the current theme from the CSS variables in styles.css. */
function themeColors() {
  const style = getComputedStyle(document.documentElement)
  const css = (name: string) => style.getPropertyValue(name).trim()
  return {
    background: css('--map-road'),
    building: css('--map-building'),
    buildingEdge: css('--map-edge'),
    laneMark: css('--map-lane'),
    accent: css('--accent'),
    outline: css('--map-outline'),
    traffic: css('--map-traffic'),
    ambulance: css('--map-ambulance'),
    ambulanceLabel: css('--map-ambulance-label'),
    beacon: css('--map-beacon'),
    emergency: css('--emergency'),
  }
}

type Colors = ReturnType<typeof themeColors>

/** A point or a direction on the grid, in cells. */
interface Point {
  x: number
  y: number
}

interface Props {
  map: MapMessage
  state: StateMessage | null
  theme: Theme
}

export default function CityCanvas({ map, state, theme }: Props) {
  const canvasRef = useRef<HTMLCanvasElement>(null)
  const interpolator = useRef(new Interpolator())
  const stateRef = useRef<StateMessage | null>(null)
  stateRef.current = state

  useEffect(() => {
    if (state) interpolator.current.add(state.time, [state.car, ...state.ambulances, ...state.traffic], performance.now())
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

    const colors = themeColors()
    let frame = 0
    const draw = () => {
      const now = performance.now()
      const current = stateRef.current
      const poses = interpolator.current.posesAt(now)
      drawCity(ctx, map, colors)
      current?.roadblocks.forEach((cell) => drawRoadblock(ctx, cell, colors))
      if (current?.emergency) drawRoute(ctx, current, poses, colors)

      for (const other of current?.traffic ?? []) {
        const pose = poses.get(other.id)
        if (pose) drawBody(ctx, pose, 15, 9, colors.traffic)
      }
      const car = poses.get('car')
      if (car) drawCar(ctx, car, current?.emergency != null, now, colors)
      for (const ambulance of current?.ambulances ?? []) {
        const pose = poses.get(ambulance.id)
        if (pose) drawAmbulance(ctx, pose, ambulance.id.replace('ambulance-', ''), ambulance.lightsOn, now, colors)
      }
      frame = requestAnimationFrame(draw)
    }
    frame = requestAnimationFrame(draw)
    return () => cancelAnimationFrame(frame)
  }, [map, theme])

  /** A click on a road sets or removes a roadblock. The server decides whether that is possible. */
  function toggleRoadblock(event: React.MouseEvent<HTMLCanvasElement>) {
    // The canvas is scaled by CSS, so the click is converted with its size on the screen
    const canvas = event.currentTarget
    const x = Math.floor((event.nativeEvent.offsetX / canvas.clientWidth) * map.width)
    const y = Math.floor((event.nativeEvent.offsetY / canvas.clientHeight) * map.height)
    if (isRoad(map, x, y)) fetch(`/api/roadblock?x=${x}&y=${y}`, { method: 'POST' })
  }

  return <canvas ref={canvasRef} className="city-canvas" onClick={toggleRoadblock} />
}

/** Shift from the middle of the road to the right-hand lane (y points down on the screen). */
function laneOffset(heading: Point): Point {
  return { x: -heading.y * LANE, y: heading.x * LANE }
}

function add(a: Point, b: Point): Point {
  return { x: a.x + b.x, y: a.y + b.y }
}

/** Where the two lanes cross when the direction changes from "before" to "after" in this cell. */
function turnPoint(cell: Point, before: Point, after: Point): Point {
  const straight = before.x === after.x && before.y === after.y
  return straight ? add(cell, laneOffset(after)) : add(add(cell, laneOffset(before)), laneOffset(after))
}

function isRoad(map: MapMessage, x: number, y: number) {
  return y >= 0 && y < map.height && x >= 0 && x < map.width && map.rows[y][x] === '.'
}

function drawCity(ctx: CanvasRenderingContext2D, map: MapMessage, colors: Colors) {
  ctx.fillStyle = colors.background
  ctx.fillRect(0, 0, map.width * CELL, map.height * CELL)

  // Buildings, with a thin line only where a building touches a road
  ctx.lineWidth = 1
  ctx.strokeStyle = colors.buildingEdge
  for (let y = 0; y < map.height; y++) {
    for (let x = 0; x < map.width; x++) {
      if (isRoad(map, x, y)) continue
      const left = x * CELL
      const top = y * CELL
      ctx.fillStyle = colors.building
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
  ctx.strokeStyle = colors.laneMark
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

/** A barrier across the whole cell, not red: red stays the colour of the emergency. */
function drawRoadblock(ctx: CanvasRenderingContext2D, cell: Point, colors: Colors) {
  const left = cell.x * CELL
  const top = cell.y * CELL
  ctx.strokeStyle = colors.outline
  ctx.lineWidth = 1.5
  ctx.strokeRect(left + 4, top + 4, CELL - 8, CELL - 8)
  ctx.beginPath()
  line(ctx, left + 4, top + CELL - 4, left + CELL - 4, top + 4)
  line(ctx, left + 4, top + 4, left + CELL - 4, top + CELL - 4)
  ctx.stroke()
}

/** The highlighted route: from the ambulance along the remaining cells to the car. */
function drawRoute(ctx: CanvasRenderingContext2D, state: StateMessage, poses: Map<string, Pose>, colors: Colors) {
  const emergency = state.emergency
  const id = emergency?.assignedAmbulanceId
  if (!emergency || !id || emergency.route.length < 2) return
  const ambulance = poses.get(id)
  if (!ambulance) return

  // The route follows the right-hand lane of every road it uses
  const cells = emergency.route
  const headings = cells.slice(1).map((c, i) => ({ x: c.x - cells[i].x, y: c.y - cells[i].y }))
  const points = cells.map((c, i) =>
    turnPoint(c, headings[i - 1] ?? headings[i], headings[i] ?? headings[i - 1]),
  )

  const pixel = (p: Point) => ({ x: p.x * CELL + CELL / 2, y: p.y * CELL + CELL / 2 })
  const start = pixel(ambulance)
  ctx.beginPath()
  ctx.moveTo(start.x, start.y)
  // points[0] belongs to the cell the ambulance is in, the line starts at the ambulance instead
  for (let i = 1; i < points.length; i++) {
    const p = pixel(points[i])
    const next = points[i + 1]
    if (!next) ctx.lineTo(p.x, p.y)
    else {
      const n = pixel(next)
      ctx.arcTo(p.x, p.y, n.x, n.y, TURN_RADIUS)
    }
  }
  ctx.lineWidth = 5
  ctx.lineCap = 'round'
  ctx.lineJoin = 'round'
  ctx.strokeStyle = colors.accent
  ctx.globalAlpha = 0.85
  ctx.stroke()
  ctx.globalAlpha = 1
}

/** A rounded rectangle turned in the direction of travel. Sizes are in pixels. */
function drawBody(ctx: CanvasRenderingContext2D, pose: Pose, length: number, width: number, fill: string, edge?: string) {
  ctx.save()
  ctx.translate(pose.x * CELL + CELL / 2, pose.y * CELL + CELL / 2)
  ctx.rotate(pose.angle)
  ctx.beginPath()
  ctx.roundRect(-length / 2, -width / 2, length, width, 3)
  ctx.fillStyle = fill
  ctx.fill()
  if (edge) {
    ctx.lineWidth = 1.5
    ctx.strokeStyle = edge
    ctx.stroke()
  }
  ctx.restore()
}

function drawCar(ctx: CanvasRenderingContext2D, pose: Pose, inEmergency: boolean, now: number, colors: Colors) {
  if (inEmergency) {
    // A thin red ring that slowly pulses
    const pulse = (now % 1200) / 1200
    ctx.beginPath()
    ctx.arc(pose.x * CELL + CELL / 2, pose.y * CELL + CELL / 2, CELL * (0.35 + pulse * 0.3), 0, Math.PI * 2)
    ctx.lineWidth = 1.5
    ctx.strokeStyle = colors.emergency
    ctx.globalAlpha = 1 - pulse
    ctx.stroke()
    ctx.globalAlpha = 1
  }
  drawBody(ctx, pose, 17, 11, inEmergency ? colors.emergency : colors.accent, colors.outline)
}

function drawAmbulance(ctx: CanvasRenderingContext2D, pose: Pose, label: string, lightsOn: boolean, now: number, colors: Colors) {
  const x = pose.x * CELL + CELL / 2
  const y = pose.y * CELL + CELL / 2
  // Flashing blue light: on for 150 ms, off for 150 ms
  const flash = lightsOn && Math.floor(now / 150) % 2 === 0
  if (flash) {
    ctx.beginPath()
    ctx.arc(x, y, CELL * 0.55, 0, Math.PI * 2)
    ctx.fillStyle = colors.beacon
    ctx.globalAlpha = 0.45
    ctx.fill()
    ctx.globalAlpha = 1
  }
  drawBody(ctx, pose, 18, 12, flash ? colors.beacon : colors.ambulance)

  ctx.fillStyle = flash ? '#ffffff' : colors.ambulanceLabel
  ctx.font = '600 10px "Outfit Variable", sans-serif'
  ctx.textAlign = 'center'
  ctx.textBaseline = 'middle'
  ctx.fillText(label, x, y + 0.5)
}
