package com.carlink

import com.carlink.DrivingConfig.BRAKING
import com.carlink.DrivingConfig.MIN_GAP
import com.carlink.DrivingConfig.PRIORITY_DISTANCE
import com.carlink.DrivingConfig.STOP_MARGIN
import com.carlink.DrivingConfig.TURN_MARGIN
import kotlin.math.max
import kotlin.math.min

/** What limits a vehicle right now: the speed it may have and how far it may still move. */
data class Limit(val speed: Double, val room: Double, val atGoal: Boolean)

/**
 * The right of way. Two rules keep vehicles apart, and an ambulance on call goes first:
 * 1. In a lane, a vehicle keeps its distance to the one in front and brakes to its speed.
 * 2. An intersection (and a cell where someone turns around) must be reserved before entering.
 */
class Road(private val map: CityMap) {

    private val reserved = HashMap<Position, Vehicle>()

    /** [goal] is the crashed car if this vehicle is the ambulance on the way to it. */
    fun limitFor(vehicle: Vehicle, others: List<Vehicle>, goal: Vehicle?): Limit {
        var speed = vehicle.maxSpeed
        var room = Double.MAX_VALUE
        var atGoal = false

        // A local function can change the variables around it
        fun stopAfter(distance: Double, speedThere: Double = 0.0) {
            room = min(room, max(distance, 0.0))
            speed = min(speed, speedToReach(speedThere, distance))
        }

        // How early an intersection has to be reserved, so that there is still room to brake
        val reserveAt = vehicle.maxSpeed * vehicle.maxSpeed / (2 * BRAKING) + 1.0
        var entry = -vehicle.s // distance to the start of path[k]

        for (k in vehicle.path.indices) {
            if (entry > reserveAt + 1) break // too far away to matter
            if (vehicle.crashed && k > 0) break // goes nowhere, so it must not reserve anything
            val cell = vehicle.path[k]
            val direction = vehicle.directionAt(k)
            val turn = vehicle.turnAt(k)
            turnSpeed(turn)?.let { speed = min(speed, speedToReach(it, entry - TURN_MARGIN)) }

            if (goal != null && cell == goal.position && k == vehicle.path.lastIndex) {
                // Right next to the car: behind it in the same lane, or beside it from the other side
                val carAt = when (goal.direction) {
                    direction -> goal.s
                    Position(-direction.x, -direction.y) -> 1.0 - goal.s // seen from the other side
                    else -> 0.5
                }
                val distance = max(entry + carAt - MIN_GAP, 0.0)
                atGoal = distance <= room // nothing else stops the ambulance earlier
                stopAfter(distance)
                break
            }

            var leader: Vehicle? = null
            var leaderAt = Double.MAX_VALUE // how far into the cell the nearest one in front is
            for (other in others) {
                if (other === vehicle || other.position != cell) continue
                val at = placeInLane(other, direction) ?: continue
                val ahead = k > 0 || at > vehicle.s || (at == vehicle.s && other.id > vehicle.id)
                if (ahead && at < leaderAt) {
                    leader = other
                    leaderAt = at
                }
            }
            if (leader != null) {
                stopAfter(entry + leaderAt - MIN_GAP, if (leader.direction == direction) leader.speed else 0.0)
            }

            // Someone else's cell: wait before it. Both limits count, a leader inside must not hide this one
            val holder = reserved[cell]
            val taken = k > 0 && holder != null && holder !== vehicle
            if (taken) stopAfter(entry - STOP_MARGIN)
            if (taken || leader != null) break // nothing further away matters

            val needsReservation = map.isIntersection(cell) || turn == Turn.BACK
            if (k > 0 && holder == null && needsReservation && entry <= reserveAt &&
                !reserve(vehicle, k, others, goal)
            ) {
                stopAfter(entry - STOP_MARGIN)
                break
            }

            // A right turn is much shorter than a left turn: distances must use the real length
            entry += if (k == 0) vehicle.curve.length else laneLength(turn)
            if (k == vehicle.path.lastIndex) stopAfter(entry) // nowhere to go from here
        }
        return Limit(speed, room, atGoal)
    }

    /**
     * Blue lights: the ambulance takes the intersections ahead of it before anyone else can,
     * so the others wait. Who is already inside, or too close to stop smoothly, drives on.
     */
    fun givePriority(ambulance: Vehicle, others: List<Vehicle>) {
        releaseAhead(ambulance) // decide again every time, the situation changes
        var entry = -ambulance.s

        for (k in ambulance.path.indices) {
            val cell = ambulance.path[k]
            if (entry > PRIORITY_DISTANCE || !map.isRoad(cell)) break

            if (k > 0 && map.isIntersection(cell)) {
                if (others.any { it !== ambulance && it.position == cell }) break
                val holder = reserved[cell]
                if (holder != null && holder !== ambulance && !canStillStop(holder, cell)) break
                reserved[cell] = ambulance
            }

            // Never claim anything behind a vehicle in front: it could not get there, and neither could we
            val somebodyInFront = others.any { other ->
                if (other === ambulance || other.position != cell) return@any false
                val at = placeInLane(other, ambulance.directionAt(k))
                at != null && (k > 0 || at > ambulance.s)
            }
            if (somebodyInFront) break

            entry += if (k == 0) ambulance.curve.length else laneLength(ambulance.turnAt(k))
        }
    }

    private fun canStillStop(vehicle: Vehicle, cell: Position): Boolean {
        val index = vehicle.path.indexOf(cell)
        if (index < 0) return true // not on its way there any more
        if (index == 0) return false // already inside

        var distance = vehicle.curve.length - vehicle.s
        for (k in 1 until index) distance += laneLength(vehicle.turnAt(k))
        return distance - STOP_MARGIN >= vehicle.speed * vehicle.speed / (2 * BRAKING)
    }

    /**
     * How far [other] is into the cell, seen from a lane with this [direction].
     * Null if it is not in that lane: oncoming traffic does not matter.
     */
    private fun placeInLane(other: Vehicle, direction: Position): Double? {
        if (other.direction == direction) return other.s
        if (other.curve.turn != Turn.BACK) return null

        // A vehicle that is turning around is still in the way of those behind it
        val point = other.pose().point
        return (point.x - other.position.x) * direction.x + (point.y - other.position.y) * direction.y + 0.5
    }

    /** Only gives the cell away if the vehicle can also leave it again ("don't block the box"). */
    private fun reserve(vehicle: Vehicle, k: Int, others: List<Vehicle>, goal: Vehicle?): Boolean {
        val cell = vehicle.path[k]
        if (others.any { it !== vehicle && it.position == cell }) return false

        val exit = vehicle.path.getOrNull(k + 1)
        if (exit != null) {
            val exitDirection = exit - cell
            val exitFull = others.any {
                // The ambulance wants to stop right before the car, so the car does not count
                it !== vehicle && it !== goal && it.position == exit && it.direction == exitDirection &&
                    (it.speed < 0.2 || it.s < MIN_GAP)
            }
            if (exitFull) return false
        }
        reserved[cell] = vehicle
        return true
    }

    /** For a vehicle that already stands in a cell without having asked for it, e.g. after Reset. */
    fun occupy(vehicle: Vehicle) {
        if (map.isIntersection(vehicle.position)) reserved[vehicle.position] = vehicle
    }

    /** Frees the cells the vehicle has left. */
    fun releaseBehind(vehicle: Vehicle) {
        if (vehicle.s < STOP_MARGIN) return // the back of the vehicle is still there
        reserved.entries.removeIf { (cell, holder) -> holder === vehicle && cell !in vehicle.path }
    }

    /** Gives back everything except the cell the vehicle is in. */
    fun releaseAhead(vehicle: Vehicle) {
        reserved.entries.removeIf { (cell, holder) -> holder === vehicle && cell != vehicle.position }
    }

    fun releaseAll(vehicle: Vehicle) {
        reserved.entries.removeIf { it.value === vehicle }
    }

    fun clear() = reserved.clear()
}
