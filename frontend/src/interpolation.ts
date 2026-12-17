import type { Vehicle } from './types'

/**
 * The server sends positions about 20 times a second, the screen draws 60 times or more.
 * We draw slightly in the past and blend between the two positions around that moment.
 */

const DELAY_MS = 100

export interface Pose {
  x: number
  y: number
  angle: number
}

interface Sample extends Pose {
  time: number // simulated milliseconds
}

/** Blends two angles the short way round, so 359° -> 1° turns by 2° and not by 358°. */
export function lerpAngle(from: number, to: number, t: number) {
  const difference = Math.atan2(Math.sin(to - from), Math.cos(to - from))
  return from + difference * t
}

export class Interpolator {
  private samples = new Map<string, Sample[]>()
  private offset = Infinity // browser clock minus server clock

  add(time: number, vehicles: Vehicle[], now: number) {
    // The fastest message shows the offset best. +1 lets it slowly follow if the clocks drift
    this.offset = Math.min(this.offset + 1, now - time)

    const seen = new Set<string>()
    for (const vehicle of vehicles) {
      seen.add(vehicle.id)
      const list = this.samples.get(vehicle.id) ?? []
      const last = list[list.length - 1]
      // A big jump is not driving (Reset): forget the past instead of gliding across the city
      if (last && Math.hypot(vehicle.x - last.x, vehicle.y - last.y) > 1.5) list.length = 0
      list.push({ time, x: vehicle.x, y: vehicle.y, angle: vehicle.angle })
      if (list.length > 10) list.shift()
      this.samples.set(vehicle.id, list)
    }
    for (const id of this.samples.keys()) {
      if (!seen.has(id)) this.samples.delete(id)
    }
  }

  posesAt(now: number): Map<string, Pose> {
    const time = now - this.offset - DELAY_MS
    const poses = new Map<string, Pose>()
    for (const [id, list] of this.samples) {
      const next = list.findIndex((s) => s.time >= time)
      if (next === -1) poses.set(id, list[list.length - 1])
      else if (next === 0) poses.set(id, list[0])
      else {
        const a = list[next - 1]
        const b = list[next]
        const t = (time - a.time) / (b.time - a.time)
        poses.set(id, {
          x: a.x + (b.x - a.x) * t,
          y: a.y + (b.y - a.y) * t,
          angle: lerpAngle(a.angle, b.angle, t),
        })
      }
    }
    return poses
  }
}
