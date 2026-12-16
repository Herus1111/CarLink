package com.carlink

import org.springframework.stereotype.Service
import kotlin.random.Random

/**
 * Something that drives along the roads.
 * [stepEveryTicks] makes a vehicle slower: 1 = moves every tick, 2 = every second tick.
 */
class Vehicle(
    val id: String,
    var position: Position,
    val stepEveryTicks: Int,
) {
    /** The cell the vehicle came from, so it does not turn around without a reason. */
    var previous: Position? = null
}

@Service
class Simulation(private val map: CityMap) {

    val car = Vehicle(id = "car", position = Position(13, 6), stepEveryTicks = 1)

    val ambulances = listOf(
        Vehicle(id = "ambulance-1", position = Position(1, 14), stepEveryTicks = 2),
        Vehicle(id = "ambulance-2", position = Position(22, 1), stepEveryTicks = 2),
    )

    private var tick = 0L

    /** Moves every vehicle whose turn it is by one cell. */
    @Synchronized
    fun step() {
        tick++
        for (vehicle in listOf(car) + ambulances) {
            if (tick % vehicle.stepEveryTicks == 0L) {
                driveRandomly(vehicle)
            }
        }
    }

    @Synchronized
    fun snapshot(): StateMessage =
        StateMessage(
            car = car.toDto(),
            ambulances = ambulances.map { it.toDto() },
        )

    /**
     * Picks a random road next to the vehicle, but not the one it just came from.
     * Only in a dead end it turns around.
     */
    private fun driveRandomly(vehicle: Vehicle) {
        val neighbors = map.roadNeighbors(vehicle.position)
        val forward = neighbors.filter { it != vehicle.previous }
        val options = forward.ifEmpty { neighbors }
        if (options.isEmpty()) return

        vehicle.previous = vehicle.position
        vehicle.position = options.random(Random)
    }

    private fun Vehicle.toDto() = VehicleDto(id = id, x = position.x, y = position.y)
}
