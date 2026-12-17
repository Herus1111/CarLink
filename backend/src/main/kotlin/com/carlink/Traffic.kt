package com.carlink

/** One direction of the road in one cell. heading (1, 0) = eastbound. */
data class Lane(val cell: Position, val heading: Position)

// Extra cost of entering a lane, in "cells of free road"
const val SLOW_PENALTY = 3 // behind a patrolling vehicle one cell takes four times as long
const val STANDING_PENALTY = 20 // a vehicle that is blocked there right now
const val U_TURN_PENALTY = 4 // turning around costs time, and it stops the route from flapping

private val DIRECTIONS = listOf(Position(1, 0), Position(-1, 0), Position(0, 1), Position(0, -1))

/**
 * Which lanes are expensive because of these vehicles. A slow vehicle slows down
 * its lane from where it is up to the next intersection, where it may turn off.
 */
fun trafficPenalties(map: CityMap, others: List<Vehicle>): Map<Lane, Int> {
    val penalties = mutableMapOf<Lane, Int>()
    for (vehicle in others) {
        val heading = vehicle.heading ?: continue // has not moved yet
        val penalty = if (vehicle.waiting > 0) STANDING_PENALTY else SLOW_PENALTY

        if (map.isIntersection(vehicle.position)) {
            // Only one vehicle fits in an intersection, so it is busy from every side
            DIRECTIONS.forEach { penalties[Lane(vehicle.position, it)] = penalty }
            continue
        }
        var cell = vehicle.position
        while (map.isRoad(cell) && !map.isIntersection(cell)) {
            penalties[Lane(cell, heading)] = penalty
            cell = Position(cell.x + heading.x, cell.y + heading.y)
        }
    }
    return penalties
}

/** Cost of driving a route that starts next to "from", the same way the Python search counts it. */
fun routeCost(from: Position, route: List<Position>, penalties: Map<Lane, Int>): Int {
    var previous = from
    var cost = 0
    for (cell in route) {
        val heading = Position(cell.x - previous.x, cell.y - previous.y)
        cost += 1 + (penalties[Lane(cell, heading)] ?: 0)
        previous = cell
    }
    return cost
}
