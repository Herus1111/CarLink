// Must match Messages.kt in the backend

export interface MapMessage {
  type: 'map'
  width: number
  height: number
  rows: string[] // '.' = road, '#' = building
}

export interface Vehicle {
  id: string
  x: number // exact position in cells, a whole number is the middle of a cell
  y: number
  angle: number // where the nose points, radians
  cellX: number
  cellY: number
}

export type AmbulanceStatus = 'PATROLLING' | 'RESPONDING' | 'ARRIVED'

export interface Ambulance extends Vehicle {
  status: AmbulanceStatus
  lightsOn: boolean
}

export interface Telemetry {
  speedKmh: number
  rpm: number
  fuelPercent: number
  rangeKm: number
}

export interface ECall {
  x: number
  y: number
  time: string
  speedBeforeStopKmh: number
  passengers: number
}

export interface Candidate {
  ambulanceId: string
  pathLength: number | null // null = no route found
  cost: number | null // path length plus traffic penalties (traffic-aware only)
  visited: number
  timeMs: number
}

export type Algorithm = 'BFS' | 'DFS' | 'A_STAR' | 'A_STAR_TRAFFIC'

export type EmergencyStatus = 'DISPATCHING' | 'EN_ROUTE' | 'ARRIVED' | 'NO_ROUTE'

export interface Emergency {
  status: EmergencyStatus
  ecall: ECall
  algorithm: string
  candidates: Candidate[]
  assignedAmbulanceId: string | null
  route: { x: number; y: number }[] // cells the ambulance still has to drive
  reroutes: number
  driveSeconds: number | null // null until the ambulance has arrived
  error: string | null
}

export interface StateMessage {
  type: 'state'
  time: number // simulated milliseconds
  algorithm: Algorithm // selected for the next emergency
  car: Vehicle
  telemetry: Telemetry
  ambulances: Ambulance[]
  traffic: Vehicle[]
  trafficCount: number
  roadblocks: { x: number; y: number }[]
  emergency: Emergency | null
}

export type ServerMessage = MapMessage | StateMessage
