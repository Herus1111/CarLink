package com.carlink

import com.fasterxml.jackson.annotation.JsonUnwrapped

// Messages sent to the browser as JSON over the WebSocket.
// "type" tells the frontend which kind of message it received.

data class MapMessage(
    val type: String = "map",
    val width: Int,
    val height: Int,
    val rows: List<String>,
)

/**
 * x and y are the exact position in cells, angle is where the nose points (radians).
 * cellX and cellY are the cell the vehicle is in.
 */
data class VehicleDto(val id: String, val x: Double, val y: Double, val angle: Double, val cellX: Int, val cellY: Int)

data class AmbulanceDto(
    // @JsonUnwrapped puts the fields of the vehicle directly into this JSON object
    @field:JsonUnwrapped val vehicle: VehicleDto,
    val status: AmbulanceStatus,
    val lightsOn: Boolean,
)

/** What the dashboard of the car shows. */
data class TelemetryDto(
    val speedKmh: Int,
    val rpm: Int,
    val fuelPercent: Double,
    val rangeKm: Int,
)

/** The automatic emergency call the car sends when it stops. */
data class ECall(
    val x: Int,
    val y: Int,
    val time: String, // ISO-8601, e.g. 2026-12-17T14:03:12Z
    val speedBeforeStopKmh: Int,
    val passengers: Int,
)

/** Route search result for one ambulance. pathLength is null if no route was found. */
data class CandidateDto(
    val ambulanceId: String,
    val pathLength: Int?,
    val cost: Int?, // path length plus traffic penalties (traffic-aware only)
    val visited: Int,
    val timeMs: Double,
)

data class EmergencyDto(
    val status: EmergencyStatus,
    val ecall: ECall,
    val algorithm: String,
    val candidates: List<CandidateDto>,
    val assignedAmbulanceId: String?,
    /** Cells the dispatched ambulance still has to drive, from its current cell to the car. */
    val route: List<Position>,
    val reroutes: Int,
    val driveSeconds: Double?, // how long the ambulance really drove, null until it arrives
    val error: String?,
)

data class StateMessage(
    val type: String = "state",
    val time: Long, // simulated milliseconds, the frontend interpolates with it
    val algorithm: Algorithm, // selected in the dropdown, used for the next emergency
    val car: VehicleDto,
    val telemetry: TelemetryDto,
    val ambulances: List<AmbulanceDto>,
    val traffic: List<VehicleDto>,
    val trafficCount: Int, // the chosen number
    val roadblocks: List<Position>,
    val emergency: EmergencyDto?, // null while everything is normal
)
