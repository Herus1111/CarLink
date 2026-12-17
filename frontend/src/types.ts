// Must match Messages.kt in the backend

export interface MapMessage {
  type: 'map'
  width: number
  height: number
  rows: string[] // '.' = road, '#' = building
}

export interface Vehicle {
  id: string
  x: number
  y: number
  dx: number // direction of travel, both 0 before the first move
  dy: number
  moveMs: number // time for one cell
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
  visited: number
}

export type EmergencyStatus = 'DISPATCHING' | 'EN_ROUTE' | 'ARRIVED' | 'NO_ROUTE'

export interface Emergency {
  status: EmergencyStatus
  ecall: ECall
  algorithm: string
  candidates: Candidate[]
  assignedAmbulanceId: string | null
  route: { x: number; y: number }[] // cells the ambulance still has to drive
  error: string | null
}

export interface StateMessage {
  type: 'state'
  car: Vehicle
  telemetry: Telemetry
  ambulances: Ambulance[]
  emergency: Emergency | null
}

export type ServerMessage = MapMessage | StateMessage
