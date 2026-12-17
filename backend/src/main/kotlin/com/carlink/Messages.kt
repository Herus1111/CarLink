package com.carlink

// Messages sent to the browser as JSON over the WebSocket.
// "type" tells the frontend which kind of message it received.

data class MapMessage(
    val type: String = "map",
    val width: Int,
    val height: Int,
    val rows: List<String>,
)

/** dx and dy are the direction of travel, moveMs is how long one cell takes: used for drawing. */
data class VehicleDto(val id: String, val x: Int, val y: Int, val dx: Int, val dy: Int, val moveMs: Long)

data class AmbulanceDto(
    val id: String,
    val x: Int,
    val y: Int,
    val dx: Int,
    val dy: Int,
    val moveMs: Long,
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
data class CandidateDto(val ambulanceId: String, val pathLength: Int?, val visited: Int)

data class EmergencyDto(
    val status: EmergencyStatus,
    val ecall: ECall,
    val algorithm: String,
    val candidates: List<CandidateDto>,
    val assignedAmbulanceId: String?,
    /** Cells the dispatched ambulance still has to drive, from its position to the car. */
    val route: List<Position>,
    val error: String?,
)

data class StateMessage(
    val type: String = "state",
    val car: VehicleDto,
    val telemetry: TelemetryDto,
    val ambulances: List<AmbulanceDto>,
    val emergency: EmergencyDto?, // null while everything is normal
)
