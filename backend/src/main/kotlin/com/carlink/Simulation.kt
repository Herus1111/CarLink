package com.carlink

import org.springframework.stereotype.Service
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

enum class AmbulanceStatus { PATROLLING, RESPONDING, ARRIVED }

enum class EmergencyStatus { DISPATCHING, EN_ROUTE, ARRIVED, NO_ROUTE }

/** Something that drives along the roads. "open" allows subclasses (Kotlin classes are final by default). */
open class Vehicle(val id: String, private val start: Position) {
    var position: Position = start

    /** The cell the vehicle came from, so it does not turn around without a reason. */
    var previous: Position? = null

    open fun reset() {
        position = start
        previous = null
    }
}

class Ambulance(id: String, start: Position) : Vehicle(id, start) {
    var status = AmbulanceStatus.PATROLLING

    /** Cells still to drive on the way to the emergency, the next one first. */
    val route = ArrayDeque<Position>()

    override fun reset() {
        super.reset()
        status = AmbulanceStatus.PATROLLING
        route.clear()
    }
}

/** One emergency, from "Simulate emergency" until "Reset". */
private class Emergency(val id: Int, val ecall: ECall) {
    var status = EmergencyStatus.DISPATCHING
    var candidates: List<CandidateDto> = emptyList()
    var assigned: Ambulance? = null
    var error: String? = null
}

/** What the dispatcher needs to search the routes, copied while the simulation is locked. */
data class DispatchJob(val emergencyId: Int, val goal: Position, val ambulanceStarts: Map<String, Position>)

@Service
class Simulation(private val map: CityMap) {

    companion object {
        // One tick is 200 ms (see SimulationLoop). A vehicle moves one cell every N ticks.
        const val CAR_EVERY_TICKS = 2 // 400 ms per cell
        const val PATROL_EVERY_TICKS = 4 // 800 ms per cell, calm
        const val RESPONDING_EVERY_TICKS = 1 // 200 ms per cell, four times faster

        const val PASSENGERS = 2
        const val START_FUEL_PERCENT = 72.0
        const val FULL_TANK_RANGE_KM = 620
    }

    val car = Vehicle(id = "car", start = Position(13, 6))

    val ambulances = listOf(
        Ambulance(id = "ambulance-1", start = Position(1, 14)),
        Ambulance(id = "ambulance-2", start = Position(22, 1)),
    )

    private var tick = 0L
    private var emergency: Emergency? = null
    private var lastEmergencyId = 0

    // Car telemetry. The speed slowly follows a target that changes from time to time.
    private var speedKmh = 0.0
    private var targetSpeedKmh = 45.0
    private var fuelPercent = START_FUEL_PERCENT

    /** Moves every vehicle whose turn it is by one cell. */
    @Synchronized
    fun step() {
        tick++
        val carDriving = emergency == null
        if (carDriving && tick % CAR_EVERY_TICKS == 0L) driveRandomly(car)
        updateTelemetry(carDriving)

        for (ambulance in ambulances) {
            when (ambulance.status) {
                // While the routes are being searched, ambulances wait, so their start cells stay valid
                AmbulanceStatus.PATROLLING ->
                    if (emergency?.status != EmergencyStatus.DISPATCHING && tick % PATROL_EVERY_TICKS == 0L) {
                        driveRandomly(ambulance)
                    }
                AmbulanceStatus.RESPONDING ->
                    if (tick % RESPONDING_EVERY_TICKS == 0L) driveAlongRoute(ambulance)
                AmbulanceStatus.ARRIVED -> Unit // stays with the car
            }
        }
    }

    /**
     * Stops the car and creates the eCall. Returns null if an emergency is already running,
     * so pressing the button twice does nothing.
     */
    @Synchronized
    fun startEmergency(): DispatchJob? {
        if (emergency != null) return null

        val eCall = ECall(
            x = car.position.x,
            y = car.position.y,
            time = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(),
            speedBeforeStopKmh = speedKmh.roundToInt(),
            passengers = PASSENGERS,
        )
        lastEmergencyId++
        emergency = Emergency(id = lastEmergencyId, ecall = eCall)
        speedKmh = 0.0

        return DispatchJob(
            emergencyId = lastEmergencyId,
            goal = car.position,
            ambulanceStarts = ambulances.associate { it.id to it.position },
        )
    }

    /** Takes the found routes and sends the ambulance with the shorter one. */
    @Synchronized
    fun dispatch(emergencyId: Int, routes: Map<String, PathResponse>) {
        val current = emergency
        // Reset was pressed while we were searching: this result is not needed any more
        if (current == null || current.id != emergencyId) return

        current.candidates = ambulances.map { ambulance ->
            val result = routes.getValue(ambulance.id)
            // A path of N cells is N - 1 steps long
            CandidateDto(ambulance.id, result.path?.let { it.size - 1 }, result.visited)
        }

        // Ambulances without a route are skipped. minByOrNull gives null if no one is left.
        val best = ambulances
            .filter { routes.getValue(it.id).path != null }
            .minByOrNull { routes.getValue(it.id).path!!.size }

        if (best == null) {
            current.status = EmergencyStatus.NO_ROUTE
            return
        }

        current.assigned = best
        current.status = EmergencyStatus.EN_ROUTE
        best.status = AmbulanceStatus.RESPONDING
        best.route.clear()
        best.route.addAll(routes.getValue(best.id).path!!.drop(1)) // the first cell is where it already is
        if (best.route.isEmpty()) arrive(best)
    }

    @Synchronized
    fun failDispatch(emergencyId: Int, reason: String) {
        val current = emergency ?: return
        if (current.id != emergencyId) return
        current.status = EmergencyStatus.NO_ROUTE
        current.error = reason
    }

    /** Back to the start: no emergency, every vehicle at its start cell. */
    @Synchronized
    fun reset() {
        emergency = null
        car.reset()
        ambulances.forEach { it.reset() }
        speedKmh = 0.0
        targetSpeedKmh = 45.0
        fuelPercent = START_FUEL_PERCENT
        tick = 0
    }

    @Synchronized
    fun snapshot(): StateMessage =
        StateMessage(
            car = VehicleDto(id = car.id, x = car.position.x, y = car.position.y),
            telemetry = TelemetryDto(
                speedKmh = speedKmh.roundToInt(),
                // Idle at 800 rpm, then roughly proportional to the speed
                rpm = if (speedKmh < 1) 800 else (800 + speedKmh * 35).roundToInt(),
                fuelPercent = (fuelPercent * 10).roundToInt() / 10.0,
                rangeKm = (fuelPercent / 100 * FULL_TANK_RANGE_KM).roundToInt(),
            ),
            ambulances = ambulances.map { it.toDto() },
            emergency = emergency?.toDto(),
        )

    private fun updateTelemetry(driving: Boolean) {
        if (!driving) {
            speedKmh = 0.0
            return
        }
        if (tick % 25 == 0L) targetSpeedKmh = Random.nextDouble(35.0, 55.0)
        speedKmh += (targetSpeedKmh - speedKmh) * 0.1
        fuelPercent = max(0.0, fuelPercent - 0.002)
    }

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

    private fun driveAlongRoute(ambulance: Ambulance) {
        val next = ambulance.route.removeFirstOrNull() ?: return
        ambulance.previous = ambulance.position
        ambulance.position = next
        if (ambulance.route.isEmpty()) arrive(ambulance)
    }

    private fun arrive(ambulance: Ambulance) {
        ambulance.status = AmbulanceStatus.ARRIVED
        emergency?.status = EmergencyStatus.ARRIVED
    }

    private fun Ambulance.toDto() = AmbulanceDto(
        id = id,
        x = position.x,
        y = position.y,
        status = status,
        lightsOn = status == AmbulanceStatus.RESPONDING,
    )

    private fun Emergency.toDto() = EmergencyDto(
        status = status,
        ecall = ecall,
        algorithm = "A*",
        candidates = candidates,
        assignedAmbulanceId = assigned?.id,
        route = assigned?.route?.toList() ?: emptyList(),
        error = error,
    )
}
