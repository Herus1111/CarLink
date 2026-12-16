package com.carlink

// Messages sent to the browser as JSON over the WebSocket.
// "type" tells the frontend which kind of message it received.

data class MapMessage(
    val type: String = "map",
    val width: Int,
    val height: Int,
    val rows: List<String>,
)

data class VehicleDto(val id: String, val x: Int, val y: Int)

data class StateMessage(
    val type: String = "state",
    val car: VehicleDto,
    val ambulances: List<VehicleDto>,
)
