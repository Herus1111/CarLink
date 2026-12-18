package com.carlink

import org.springframework.stereotype.Service
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

enum class EmergencyStatus { DISPATCHING, EN_ROUTE, ARRIVED, NO_ROUTE }

/** One emergency, from "Simulate emergency" until "Reset". */
private class Emergency(val id: Int, val ecall: ECall, val algorithm: Algorithm) {
    var status = EmergencyStatus.DISPATCHING
    var candidates: List<CandidateDto> = emptyList()
    var assigned: Ambulance? = null
    var error: String? = null

    var dispatchedAt = 0L // System.nanoTime()
    var driveSeconds: Double? = null
    var reroutes = 0
    var lastRouteChangeAt = 0.0 // simulation seconds
    var lastTraffic: Map<Lane, Int> = emptyMap()
    var routeBlocked = false // a roadblock is on the route, a new one is needed
    var retry = false // no route was found, but the roadblocks have changed since
}

/** What the dispatcher needs to search the routes, copied while the simulation is locked. */
data class DispatchJob(
    val emergencyId: Int,
    val algorithm: Algorithm,
    val goal: Position,
    val searches: Map<String, Search>, // one per ambulance
    val rows: List<String>, // the map with the roadblocks of this moment
)

data class Search(val start: Position, val penalties: Map<Lane, Int>)

data class RerouteJob(
    val emergencyId: Int,
    val start: Position,
    val goal: Position,
    val penalties: Map<Lane, Int>,
    val algorithm: Algorithm = Algorithm.A_STAR_TRAFFIC,
    val rows: List<String> = emptyList(),
)

@Service
class Simulation(private val map: CityMap) {

    /** A test can set a generator with a seed, to get the same "random" drive again. */
    var random: Random = Random

    companion object {
        /** After this many seconds of standing a randomly driving vehicle tries another way. */
        const val REPLAN_AFTER = 3.0

        /** After this many seconds it turns around. */
        const val TURN_AROUND_AFTER = 6.0

        /** A traffic car that still stands after this is moved to a free road somewhere else. */
        const val RELOCATE_AFTER = 12.0

        const val DEFAULT_TRAFFIC = 15
        const val MAX_TRAFFIC = 50

        /** How many cells ahead a randomly driving vehicle has decided on. */
        const val PLAN_AHEAD = 8

        // A new route is only taken if it is clearly better, so the ambulance does not switch back and forth
        const val MIN_SAVING = 4
        const val MIN_SAVING_PART = 0.2
        const val SECONDS_BETWEEN_REROUTES = 3.0

        const val PASSENGERS = 2
        const val START_FUEL_PERCENT = 72.0
        const val FULL_TANK_RANGE_KM = 620
        const val FUEL_PERCENT_PER_CELL = 0.01
    }

    val car = Vehicle(id = "car", maxSpeed = DrivingConfig.CAR_SPEED)
    val ambulances = listOf(Ambulance("ambulance-1"), Ambulance("ambulance-2"))

    private val road = Road(map)
    val traffic = mutableListOf<TrafficCar>()
    private var trafficCount = DEFAULT_TRAFFIC
    private var lastTrafficId = 0

    /** How often a stuck traffic car had to be moved. Should stay rare. */
    private var relocationCount = 0
    val relocations: Int get() = relocationCount // others may only read it

    // A getter without a field: the list is put together each time it is used
    private val vehicles: List<Vehicle> get() = listOf(car) + ambulances + traffic

    private val roadCells = (0 until map.height)
        .flatMap { y -> (0 until map.width).map { x -> Position(x, y) } }
        .filter { map.isRoad(it) }

    private var time = 0.0 // seconds simulated so far
    private var emergency: Emergency? = null
    private var lastEmergencyId = 0
    private var algorithm = Algorithm.A_STAR
    private var fuelPercent = START_FUEL_PERCENT

    // "init" runs when the object is created, like the body of a Java constructor
    init {
        placeAtStart()
    }

    private fun placeAtStart() {
        road.clear()
        map.clearRoadblocks()
        car.place(Position(10, 6), Position(1, 0))
        ambulances[0].place(Position(1, 14), Position(-1, 0))
        ambulances[1].place(Position(22, 1), Position(1, 0))
        traffic.clear()
        for (vehicle in listOf(car) + ambulances) {
            extendPath(vehicle)
            vehicle.s = vehicle.curve.length / 2
            road.occupy(vehicle)
        }
        fillTraffic()
    }

    /** Takes effect at once: the newest cars disappear, new ones appear on free roads. */
    @Synchronized
    fun setTrafficCount(count: Int) {
        trafficCount = count.coerceIn(0, MAX_TRAFFIC) // never trust a number from outside
        while (traffic.size > trafficCount) road.releaseAll(traffic.removeLast())
        fillTraffic()
    }

    /**
     * Puts a roadblock on a road cell or takes it away. False if that is not possible:
     * no road there, or the car or an ambulance is standing on it.
     */
    @Synchronized
    fun toggleRoadblock(cell: Position): Boolean {
        if (!map.isAsphalt(cell)) return false
        val adding = map.isRoad(cell)
        if (adding && (listOf(car) + ambulances).any { it.position == cell }) return false

        map.toggleRoadblock(cell)
        if (adding) {
            for (vehicle in traffic.filter { it.position == cell }) {
                road.releaseAll(vehicle)
                placeSomewhere(vehicle)
            }
            vehicles.forEach { cutBeforeRoadblock(it) }
        }
        emergency?.let { if (it.status == EmergencyStatus.NO_ROUTE) it.retry = true }
        return true
    }

    /**
     * Forgets everything from the first blocked cell on. The next cell (path[1]) stays, because
     * the vehicle is already on its way there: drive() turns it around if that one is blocked.
     */
    private fun cutBeforeRoadblock(vehicle: Vehicle) {
        if (vehicle.path.drop(1).all { map.isRoad(it) }) return
        if (isResponding(vehicle)) emergency?.routeBlocked = true

        val firstBlocked = vehicle.path.indices.first { it > 0 && !map.isRoad(vehicle.path[it]) }
        val keep = max(firstBlocked, 2)
        while (vehicle.path.size > keep) vehicle.path.removeLast()
        road.releaseAhead(vehicle)
    }

    private fun fillTraffic() {
        while (traffic.size < trafficCount) {
            val car = TrafficCar("traffic-${++lastTrafficId}")
            if (!placeSomewhere(car)) return // the city is full
            traffic.add(car)
        }
    }

    /** Puts a vehicle on a free piece of road, as far from the others as possible. */
    private fun placeSomewhere(vehicle: Vehicle): Boolean {
        val others = vehicles.filter { it !== vehicle }
        fun freeCells(distance: Int) = roadCells.filter { cell ->
            map.isRoad(cell) && !map.isIntersection(cell) && others.none { manhattan(it.position, cell) < distance }
        }

        val cell = freeCells(3).ifEmpty { freeCells(1) }.randomOrNull(random) ?: return false
        val neighbor = map.roadNeighbors(cell).randomOrNull(random) ?: return false
        val direction = neighbor - cell
        vehicle.place(cell, direction)
        extendPath(vehicle)
        vehicle.s = vehicle.curve.length / 2
        return true
    }

    private fun manhattan(a: Position, b: Position) = abs(a.x - b.x) + abs(a.y - b.y)

    /** Lets [dt] seconds pass. */
    @Synchronized
    fun step(dt: Double) {
        time += dt
        // The responding ambulance goes first, then whoever has been waiting longest
        val order = vehicles.sortedWith(
            compareByDescending<Vehicle> { isResponding(it) }.thenByDescending { it.waiting },
        )
        for (vehicle in order) {
            if (vehicle is Ambulance) {
                // While the routes are being searched, ambulances wait, so their start cells stay valid
                if (emergency?.status == EmergencyStatus.DISPATCHING) continue
                if (vehicle.status == AmbulanceStatus.ARRIVED) continue
            }
            drive(vehicle, dt)
        }
        fuelPercent = max(0.0, fuelPercent - car.speed * dt * FUEL_PERCENT_PER_CELL)
    }

    private fun isResponding(vehicle: Vehicle) =
        vehicle is Ambulance && vehicle.status == AmbulanceStatus.RESPONDING

    private fun drive(vehicle: Vehicle, dt: Double) {
        val responding = isResponding(vehicle)
        // A roadblock right in front: the only way is back
        if (!vehicle.crashed && vehicle.path.size > 1 && !map.isRoad(vehicle.path[1])) turnAround(vehicle)
        if (!responding && !vehicle.crashed) extendPath(vehicle)

        if (responding) road.givePriority(vehicle, vehicles)
        val limit = road.limitFor(vehicle, vehicles, goal = if (responding) car else null)
        val allowed = if (vehicle.crashed) 0.0 else limit.speed
        // A crashed car must not roll into the next cell, the ambulance is already on its way there
        val room = if (vehicle.crashed) min(limit.room, vehicle.curve.length - vehicle.s - 0.01) else limit.room

        val distance = min(nextSpeed(vehicle.speed, allowed, dt) * dt, max(room, 0.0))
        vehicle.speed = distance / dt
        advance(vehicle, distance)
        road.releaseBehind(vehicle)

        if (responding && limit.atGoal && limit.room - distance < 0.05) {
            arrive(vehicle as Ambulance) // "as" is a cast, like (Ambulance) vehicle
        } else if (!vehicle.crashed) {
            handleWaiting(vehicle, dt)
        }
    }

    private fun advance(vehicle: Vehicle, distance: Double) {
        vehicle.s += distance
        while (vehicle.s >= vehicle.curve.length && vehicle.path.size > 1) {
            vehicle.s -= vehicle.curve.length
            val left = vehicle.path.removeFirst()
            vehicle.direction = vehicle.position - left
            vehicle.shapeCurve()
        }
        vehicle.s = min(vehicle.s, vehicle.curve.length)
    }

    /**
     * Makes sure the vehicle knows where it goes. A traffic car gets the way to a random destination,
     * the car and the patrolling ambulances wander. Only in a dead end a vehicle turns back.
     */
    private fun extendPath(vehicle: Vehicle) {
        val hadNoNextCell = vehicle.path.size == 1
        while (vehicle.path.size < PLAN_AHEAD) {
            val last = vehicle.path.last()
            val before = if (vehicle.path.size > 1) vehicle.path[vehicle.path.size - 2] else last - vehicle.direction

            if (vehicle is TrafficCar) {
                val route = RoadRouter.route(map, last, before, roadCells.random(random))
                if (!route.isNullOrEmpty()) {
                    vehicle.path.addAll(route)
                    continue
                }
            }
            val neighbors = map.roadNeighbors(last)
            val next = neighbors.filter { it != before }.ifEmpty { neighbors }.randomOrNull(random) ?: break
            vehicle.path.add(next)
        }
        if (hadNoNextCell) vehicle.shapeCurve()
    }

    /** Prevents endless waiting. The responding ambulance never changes its route because of others. */
    private fun handleWaiting(vehicle: Vehicle, dt: Double) {
        if (vehicle.speed > 0.05) {
            vehicle.waiting = 0.0
            vehicle.replanned = false
            return
        }
        vehicle.waiting += dt
        if (isResponding(vehicle)) return // its intersections are handled by givePriority
        if (vehicle.waiting > 1.0) road.releaseAhead(vehicle) // do not sit on an intersection

        if (vehicle is TrafficCar && vehicle.waiting > RELOCATE_AFTER) {
            road.releaseAll(vehicle)
            if (placeSomewhere(vehicle)) relocationCount++
        } else if (vehicle.waiting > TURN_AROUND_AFTER) {
            turnAround(vehicle)
        } else if (vehicle.waiting > REPLAN_AFTER && !vehicle.replanned) {
            // Keep the next cell (the curve already leads there) and choose the rest again
            while (vehicle.path.size > 2) vehicle.path.removeLast()
            vehicle.replanned = true
            road.releaseAhead(vehicle)
        }
    }

    private fun turnAround(vehicle: Vehicle) {
        val here = vehicle.position
        val back = here - (here + vehicle.direction) // the opposite direction
        val occupied = vehicles.any { it !== vehicle && it.position == here && it.direction == back }
        if (occupied || !map.isRoad(here + back)) return

        road.releaseAhead(vehicle)
        val curve = turnAroundCurve(vehicle.pose(), here, back)
        vehicle.path.clear()
        vehicle.path.add(here)
        vehicle.path.add(here + back)
        vehicle.direction = back
        vehicle.curve = curve
        vehicle.s = 0.0
        // The responding ambulance gets the rest from the path search, not at random
        if (!isResponding(vehicle)) extendPath(vehicle)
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
            speedBeforeStopKmh = speedKmh(),
            passengers = PASSENGERS,
        )
        lastEmergencyId++
        emergency = Emergency(id = lastEmergencyId, ecall = eCall, algorithm = algorithm)
        car.crashed = true
        road.releaseAhead(car)

        return DispatchJob(
            emergencyId = lastEmergencyId,
            algorithm = algorithm,
            goal = car.position,
            searches = searches(algorithm),
            rows = map.currentRows(),
        )
    }

    private fun searches(algorithm: Algorithm) =
        ambulances.associate { it.id to Search(searchStart(it), penaltiesFor(it, algorithm)) }

    /** After "no route": searches again once the roadblocks have changed. */
    @Synchronized
    fun retryJob(): DispatchJob? {
        val current = emergency ?: return null
        if (!current.retry || current.status != EmergencyStatus.NO_ROUTE || current.assigned != null) return null
        current.retry = false
        current.status = EmergencyStatus.DISPATCHING
        current.error = null
        return DispatchJob(current.id, current.algorithm, car.position, searches(current.algorithm), map.currentRows())
    }

    /**
     * A route starts at the next cell: the ambulance is already on the curve that leads there,
     * so that step cannot be changed any more.
     */
    private fun searchStart(ambulance: Ambulance) =
        ambulance.path.getOrNull(1)?.takeIf { map.isRoad(it) } ?: ambulance.position

    @Synchronized
    fun selectAlgorithm(selected: Algorithm) {
        algorithm = selected
    }

    /** Only the traffic-aware search looks at other vehicles. */
    private fun penaltiesFor(ambulance: Ambulance, algorithm: Algorithm): Map<Lane, Int> =
        if (algorithm == Algorithm.A_STAR_TRAFFIC) {
            // The car is the goal, not an obstacle
            trafficPenalties(map, vehicles.filter { it !== ambulance && it !== car })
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
        best.waiting = 0.0
        follow(best, routes.getValue(best.id).path!!)
        current.dispatchedAt = System.nanoTime()
        current.lastRouteChangeAt = time - SECONDS_BETWEEN_REROUTES // may reroute right away
        current.lastTraffic = penaltiesFor(best, current.algorithm)
    }

    /** Replaces everything after the current cell. [route] starts at searchStart(). */
    private fun follow(ambulance: Ambulance, route: List<Position>) {
        road.releaseAhead(ambulance)
        val here = ambulance.position
        val oldNext = ambulance.path.getOrNull(1)
        ambulance.path.clear()
        ambulance.path.add(here)
        ambulance.path.addAll(if (route.first() == here) route.drop(1) else route)
        if (ambulance.path.getOrNull(1) != oldNext) ambulance.shapeCurve()
        // The map may have changed while the search was running
        emergency?.routeBlocked = false
        cutBeforeRoadblock(ambulance)
    }

    /**
     * Null if there is nothing to do. A blocked route is searched again with every algorithm,
     * a slow one only by the traffic-aware search.
     */
    @Synchronized
    fun rerouteJob(): RerouteJob? {
        val current = emergency ?: return null
        val ambulance = current.assigned ?: return null
        // With "no route" it is only worth asking again after the roadblocks have changed
        val blocked = current.routeBlocked && (current.status == EmergencyStatus.EN_ROUTE || current.retry)
        if (current.status == EmergencyStatus.NO_ROUTE && !blocked) return null
        if (blocked) {
            // The ambulance first has to turn around (see drive)
            if (ambulance.path.size > 1 && !map.isRoad(ambulance.path[1])) return null
            current.retry = false
            val penalties = penaltiesFor(ambulance, current.algorithm)
            return RerouteJob(
                current.id, searchStart(ambulance), car.position, penalties, current.algorithm, map.currentRows(),
            )
        }

        if (current.algorithm != Algorithm.A_STAR_TRAFFIC || current.status != EmergencyStatus.EN_ROUTE) return null
        if (time - current.lastRouteChangeAt < SECONDS_BETWEEN_REROUTES) return null

        val traffic = penaltiesFor(ambulance, current.algorithm)
        // A blocked ambulance is checked again even if nothing else changed
        if (traffic == current.lastTraffic && ambulance.waiting == 0.0) return null
        current.lastTraffic = traffic

        val penalties = withUTurnPenalty(ambulance, traffic)
        return RerouteJob(current.id, searchStart(ambulance), car.position, penalties, rows = map.currentRows())
    }

    @Synchronized
    fun applyReroute(job: RerouteJob, response: PathResponse): Boolean {
        val current = emergency ?: return false
        val ambulance = current.assigned ?: return false
        // Outdated: after a reset, or the ambulance has moved on while we were searching
        if (current.id != job.emergencyId || ambulance.status != AmbulanceStatus.RESPONDING) return false
        // The ambulance has moved on: a blocked route is simply searched again in a moment
        if (searchStart(ambulance) != job.start) return false

        val path = response.path
        if (current.routeBlocked) {
            if (path == null) {
                current.status = EmergencyStatus.NO_ROUTE // the ambulance waits before the roadblock
                return false
            }
            current.status = EmergencyStatus.EN_ROUTE
        } else {
            // Only because of traffic: the new route has to be clearly better
            val newCost = response.cost ?: return false
            val oldCost = routeCost(job.start, ambulance.path.drop(2), job.penalties)
            val saving = oldCost - newCost
            if (path == null || saving < MIN_SAVING || saving < oldCost * MIN_SAVING_PART) return false
        }

        follow(ambulance, path)
        current.reroutes++
        current.lastRouteChangeAt = time
        return true
    }

    private fun withUTurnPenalty(ambulance: Ambulance, traffic: Map<Lane, Int>): Map<Lane, Int> {
        val here = ambulance.position
        val lane = Lane(here, here - searchStart(ambulance))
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
        ambulances.forEach { it.status = AmbulanceStatus.PATROLLING }
        fuelPercent = START_FUEL_PERCENT
        placeAtStart()
    }

    private fun speedKmh() = (car.speed * DrivingConfig.KMH_PER_CELL_PER_SECOND).roundToInt()

    @Synchronized
    fun snapshot(): StateMessage {
        val speed = speedKmh()
        return StateMessage(
            time = (time * 1000).toLong(),
            algorithm = algorithm,
            car = car.toDto(),
            telemetry = TelemetryDto(
                speedKmh = speed,
                // Idle at 800 rpm, then roughly proportional to the speed
                rpm = 800 + speed * 35,
                fuelPercent = (fuelPercent * 10).roundToInt() / 10.0,
                rangeKm = (fuelPercent / 100 * FULL_TANK_RANGE_KM).roundToInt(),
            ),
            ambulances = ambulances.map { it.toAmbulanceDto() },
            traffic = traffic.map { it.toDto() },
            trafficCount = trafficCount,
            roadblocks = map.roadblocks,
            emergency = emergency?.toDto(),
        )
    }

    private fun arrive(ambulance: Ambulance) {
        ambulance.status = AmbulanceStatus.ARRIVED
        ambulance.speed = 0.0
        road.releaseAhead(ambulance)
        emergency?.let {
            it.status = EmergencyStatus.ARRIVED
            it.driveSeconds = (System.nanoTime() - it.dispatchedAt) / 1_000_000_000.0
        }
    }

    private fun Vehicle.toDto(): VehicleDto {
        val pose = pose()
        return VehicleDto(
            id = id,
            x = round3(pose.point.x),
            y = round3(pose.point.y),
            angle = round3(pose.angle),
            cellX = position.x,
            cellY = position.y,
        )
    }

    // Three digits are enough for drawing and keep the messages small
    private fun round3(value: Double) = (value * 1000).roundToInt() / 1000.0

    private fun Ambulance.toAmbulanceDto() = AmbulanceDto(
        vehicle = toDto(),
        status = status,
        lightsOn = status == AmbulanceStatus.RESPONDING,
    )

    private fun Emergency.toDto() = EmergencyDto(
        status = status,
        ecall = ecall,
        algorithm = algorithm.label,
        candidates = candidates,
        assignedAmbulanceId = assigned?.id,
        // From the current cell to the car, empty once the ambulance is there
        route = assigned?.takeIf { it.status == AmbulanceStatus.RESPONDING }?.path?.toList() ?: emptyList(),
        reroutes = reroutes,
        driveSeconds = driveSeconds,
        error = error,
    )
}
