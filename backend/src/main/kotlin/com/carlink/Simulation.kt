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

    /** Direction of travel, for example (1, 0) = east. It decides the lane. Null before the first move. */
    var heading: Position? = null

    /** The cell a randomly driving vehicle wants to enter. It is kept while the vehicle waits. */
    var next: Position? = null

    var cooldown = 0 // ticks until the vehicle may move again
    var waiting = 0 // ticks the vehicle has been blocked

    open fun reset() {
        position = start
        previous = null
        heading = null
        next = null
        cooldown = 0
        waiting = 0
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
private class Emergency(val id: Int, val ecall: ECall, val algorithm: Algorithm) {
    var status = EmergencyStatus.DISPATCHING
    var candidates: List<CandidateDto> = emptyList()
    var assigned: Ambulance? = null
    var error: String? = null

    var dispatchedAt = 0L // System.nanoTime()
    var driveSeconds: Double? = null
    var reroutes = 0
    var lastRouteChangeTick = 0L
    var lastTraffic: Map<Lane, Int> = emptyMap()
}

/** What the dispatcher needs to search the routes, copied while the simulation is locked. */
data class DispatchJob(
    val emergencyId: Int,
    val algorithm: Algorithm,
    val goal: Position,
    val searches: Map<String, Search>, // one per ambulance
)

data class Search(val start: Position, val penalties: Map<Lane, Int>)

data class RerouteJob(val emergencyId: Int, val start: Position, val goal: Position, val penalties: Map<Lane, Int>)

@Service
class Simulation(private val map: CityMap) {

    companion object {
        // One tick is 200 ms (see SimulationLoop). A vehicle moves one cell every N ticks.
        const val CAR_EVERY_TICKS = 2 // 400 ms per cell
        const val PATROL_EVERY_TICKS = 4 // 800 ms per cell, calm
        const val RESPONDING_EVERY_TICKS = 1 // 200 ms per cell, four times faster
        const val TICK_MS = 200L

        /** After this many blocked ticks (2 s) a randomly driving vehicle gives way. */
        const val PATIENCE_TICKS = 10

        // A new route is only taken if it is clearly better, so the ambulance does not switch back and forth
        const val MIN_SAVING = 4
        const val MIN_SAVING_PART = 0.2
        const val MIN_TICKS_BETWEEN_REROUTES = 15 // 3 s

        const val PASSENGERS = 2
        const val START_FUEL_PERCENT = 72.0
        const val FULL_TANK_RANGE_KM = 620
    }

    val car = Vehicle(id = "car", start = Position(13, 6))

    val ambulances = listOf(
        Ambulance(id = "ambulance-1", start = Position(1, 14)),
        Ambulance(id = "ambulance-2", start = Position(22, 1)),
    )

    private val vehicles: List<Vehicle> = listOf(car) + ambulances

    private var tick = 0L
    private var emergency: Emergency? = null
    private var lastEmergencyId = 0
    private var algorithm = Algorithm.A_STAR

    // Car telemetry. The speed slowly follows a target that changes from time to time.
    private var speedKmh = 0.0
    private var targetSpeedKmh = 45.0
    private var fuelPercent = START_FUEL_PERCENT

    /** Moves every vehicle whose turn it is by one cell, if its lane is free. */
    @Synchronized
    fun step() {
        tick++
        val carDriving = emergency == null

        // The responding ambulance moves first, so it gets a free intersection before the others
        for (ambulance in ambulances.sortedBy { it.status != AmbulanceStatus.RESPONDING }) {
            when (ambulance.status) {
                // While the routes are being searched, ambulances wait, so their start cells stay valid
                AmbulanceStatus.PATROLLING ->
                    if (emergency?.status != EmergencyStatus.DISPATCHING) {
                        driveRandomly(ambulance, PATROL_EVERY_TICKS)
                    }
                AmbulanceStatus.RESPONDING -> driveAlongRoute(ambulance)
                AmbulanceStatus.ARRIVED -> Unit // stays with the car
            }
        }

        if (carDriving) driveRandomly(car, CAR_EVERY_TICKS)
        updateTelemetry(carDriving && car.waiting == 0)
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
        emergency = Emergency(id = lastEmergencyId, ecall = eCall, algorithm = algorithm)
        speedKmh = 0.0

        return DispatchJob(
            emergencyId = lastEmergencyId,
            algorithm = algorithm,
            goal = car.position,
            searches = ambulances.associate { it.id to Search(it.position, penaltiesFor(it, algorithm)) },
        )
    }

    @Synchronized
    fun selectAlgorithm(selected: Algorithm) {
        algorithm = selected
    }

    /** Only the traffic-aware search looks at other vehicles. The car is the goal, not an obstacle. */
    private fun penaltiesFor(ambulance: Ambulance, algorithm: Algorithm): Map<Lane, Int> =
        if (algorithm == Algorithm.A_STAR_TRAFFIC) {
            trafficPenalties(map, ambulances.filter { it !== ambulance })
        } else {
            emptyMap()
        }

    /** Takes the found routes and sends the ambulance with the cheaper one. */
    @Synchronized
    fun dispatch(emergencyId: Int, routes: Map<String, PathResponse>) {
        val current = emergency
        // Reset was pressed while we were searching: this result is not needed any more
        if (current == null || current.id != emergencyId) return

        current.candidates = ambulances.map { ambulance ->
            val result = routes.getValue(ambulance.id)
            // A path of N cells is N - 1 steps long
            val length = result.path?.let { it.size - 1 }
            CandidateDto(ambulance.id, length, result.cost ?: length, result.visited, result.timeMs)
        }

        // Ambulances without a route are skipped. minByOrNull gives null if no one is left.
        val best = ambulances
            .filter { routes.getValue(it.id).path != null }
            // For BFS, DFS and A* the cost is the path length, for traffic-aware it includes the traffic
            .minByOrNull { routes.getValue(it.id).let { r -> r.cost ?: r.path!!.size } }

        if (best == null) {
            current.status = EmergencyStatus.NO_ROUTE
            return
        }

        current.assigned = best
        current.status = EmergencyStatus.EN_ROUTE
        best.status = AmbulanceStatus.RESPONDING
        best.route.clear()
        best.route.addAll(routes.getValue(best.id).path!!.drop(1)) // the first cell is where it already is
        best.cooldown = 0
        best.waiting = 0
        current.dispatchedAt = System.nanoTime()
        current.lastRouteChangeTick = tick - MIN_TICKS_BETWEEN_REROUTES // may reroute right away
        current.lastTraffic = penaltiesFor(best, current.algorithm)
        if (best.route.size <= 1) arrive(best)
    }

    /** Null if there is nothing to do: no traffic-aware drive, rerouted just now, or same traffic. */
    @Synchronized
    fun rerouteJob(): RerouteJob? {
        val current = emergency ?: return null
        if (current.algorithm != Algorithm.A_STAR_TRAFFIC || current.status != EmergencyStatus.EN_ROUTE) return null
        if (tick - current.lastRouteChangeTick < MIN_TICKS_BETWEEN_REROUTES) return null

        val ambulance = current.assigned ?: return null
        val traffic = penaltiesFor(ambulance, current.algorithm)
        // A blocked ambulance is checked again even if nothing else changed
        if (traffic == current.lastTraffic && ambulance.waiting == 0) return null
        current.lastTraffic = traffic

        return RerouteJob(current.id, ambulance.position, car.position, withUTurnPenalty(ambulance, traffic))
    }

    @Synchronized
    fun applyReroute(job: RerouteJob, response: PathResponse): Boolean {
        val current = emergency ?: return false
        val ambulance = current.assigned ?: return false
        // Outdated: after a reset, or the ambulance has moved on while we were searching
        if (current.id != job.emergencyId || current.status != EmergencyStatus.EN_ROUTE) return false
        if (ambulance.position != job.start) return false

        val path = response.path ?: return false
        val newCost = response.cost ?: return false
        val oldCost = routeCost(job.start, ambulance.route, job.penalties)
        val saving = oldCost - newCost
        if (saving < MIN_SAVING || saving < oldCost * MIN_SAVING_PART) return false

        ambulance.route.clear()
        ambulance.route.addAll(path.drop(1))
        current.reroutes++
        current.lastRouteChangeTick = tick
        return true
    }

    private fun withUTurnPenalty(ambulance: Ambulance, traffic: Map<Lane, Int>): Map<Lane, Int> {
        val heading = ambulance.heading ?: return traffic
        val behind = Position(ambulance.position.x - heading.x, ambulance.position.y - heading.y)
        val lane = Lane(behind, Position(-heading.x, -heading.y))
        return traffic + (lane to (traffic[lane] ?: 0) + U_TURN_PENALTY)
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
            algorithm = algorithm,
            car = VehicleDto(
                id = car.id,
                x = car.position.x,
                y = car.position.y,
                dx = car.heading?.x ?: 0,
                dy = car.heading?.y ?: 0,
                moveMs = CAR_EVERY_TICKS * TICK_MS,
            ),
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
     * Only in a dead end it turns around. If the lane is taken, the vehicle waits.
     */
    private fun driveRandomly(vehicle: Vehicle, everyTicks: Int) {
        if (!isReady(vehicle)) return
        val next = vehicle.next ?: chooseNext(vehicle) ?: return
        vehicle.next = next

        if (isFree(vehicle, next)) {
            moveTo(vehicle, next, everyTicks)
        } else if (++vehicle.waiting > PATIENCE_TICKS) {
            giveWay(vehicle)
        }
    }

    private fun chooseNext(vehicle: Vehicle): Position? {
        val neighbors = map.roadNeighbors(vehicle.position)
        val forward = neighbors.filter { it != vehicle.previous }
        return forward.ifEmpty { neighbors }.randomOrNull(Random)
    }

    /**
     * Prevents endless blocking: after waiting too long, take any free road, also back.
     * If there is none, turn around on the spot, which frees the lane for the vehicle behind.
     */
    private fun giveWay(vehicle: Vehicle) {
        vehicle.waiting = 0
        val free = map.roadNeighbors(vehicle.position).filter { isFree(vehicle, it) }
        if (free.isNotEmpty()) {
            vehicle.next = free.random(Random)
            return
        }

        val back = vehicle.heading?.let { Position(-it.x, -it.y) } ?: return
        if (vehicles.none { it !== vehicle && it.position == vehicle.position && it.heading == back }) {
            vehicle.heading = back
            vehicle.previous = vehicle.next
            vehicle.next = null
        }
    }

    /** The responding ambulance never changes its route because of others, it waits. */
    private fun driveAlongRoute(ambulance: Ambulance) {
        if (!isReady(ambulance)) return
        val next = ambulance.route.firstOrNull() ?: return
        if (!isFree(ambulance, next)) {
            ambulance.waiting++
            return
        }
        ambulance.route.removeFirst()
        moveTo(ambulance, next, RESPONDING_EVERY_TICKS)
        // The last cell of the route is the car itself: stop right next to it
        if (ambulance.route.size <= 1) arrive(ambulance)
    }

    private fun isReady(vehicle: Vehicle): Boolean {
        if (vehicle.cooldown > 0) vehicle.cooldown--
        return vehicle.cooldown == 0
    }

    /**
     * A cell has one lane per direction, so oncoming traffic does not block.
     * An intersection is used by only one vehicle at a time.
     */
    private fun isFree(vehicle: Vehicle, cell: Position): Boolean {
        val heading = direction(vehicle.position, cell)
        return vehicles.none { other ->
            other !== vehicle &&
                other.position == cell &&
                (map.isIntersection(cell) || other.heading == null || other.heading == heading)
        }
    }

    private fun moveTo(vehicle: Vehicle, cell: Position, everyTicks: Int) {
        vehicle.heading = direction(vehicle.position, cell)
        vehicle.previous = vehicle.position
        vehicle.position = cell
        vehicle.next = null
        vehicle.waiting = 0
        vehicle.cooldown = everyTicks
    }

    private fun direction(from: Position, to: Position) = Position(to.x - from.x, to.y - from.y)

    private fun arrive(ambulance: Ambulance) {
        ambulance.status = AmbulanceStatus.ARRIVED
        ambulance.route.clear() // nothing left to drive or to highlight
        emergency?.let {
            it.status = EmergencyStatus.ARRIVED
            it.driveSeconds = (System.nanoTime() - it.dispatchedAt) / 1_000_000_000.0
        }
    }

    private fun Ambulance.toDto() = AmbulanceDto(
        id = id,
        x = position.x,
        y = position.y,
        dx = heading?.x ?: 0,
        dy = heading?.y ?: 0,
        moveMs = TICK_MS *
            if (status == AmbulanceStatus.RESPONDING) RESPONDING_EVERY_TICKS else PATROL_EVERY_TICKS,
        status = status,
        lightsOn = status == AmbulanceStatus.RESPONDING,
    )

    private fun Emergency.toDto() = EmergencyDto(
        status = status,
        ecall = ecall,
        algorithm = algorithm.label,
        candidates = candidates,
        assignedAmbulanceId = assigned?.id,
        route = assigned?.route?.toList() ?: emptyList(),
        reroutes = reroutes,
        driveSeconds = driveSeconds,
        error = error,
    )
}
