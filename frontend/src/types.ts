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
}

export interface StateMessage {
  type: 'state'
  car: Vehicle
  ambulances: Vehicle[]
}

export type ServerMessage = MapMessage | StateMessage
