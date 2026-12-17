package com.carlink

/** One direction of the road in one cell. heading (1, 0) = eastbound. */
data class Lane(val cell: Position, val heading: Position)

// Extra cost of entering a lane, in "cells of free road"
const val SLOW_PENALTY = 3 // a driving vehicle: the ambulance has to follow at its speed
const val STANDING_PENALTY = 12 // a vehicle that is blocked there right now
const val U_TURN_PENALTY = 4 // turning around costs time, and it stops the route from flapping

private val DIRECTIONS = listOf(Position(1, 0), Position(-1, 0), Position(0, 1), Position(0, -1))

/**
 * Which lanes are expensive because of these vehicles. Every vehicle makes the lane it is in
 * more expensive, so a queue of cars adds up to a large penalty.
 */
fun trafficPenalties(map: CityMap, others: List<Vehicle>): Map<Lane, Int> {
    val penalties = mutableMapOf<Lane, Int>()
    for (vehicle in others) {
        val penalty = if (vehicle.waiting > 0.5) STANDING_PENALTY else SLOW_PENALTY
        // Only one vehicle fits in an intersection, so there it is busy from every side
        val directions = if (map.isIntersection(vehicle.position)) DIRECTIONS else listOf(vehicle.direction)
        for (direction in directions) {
            // merge: put the value, or add it to the one that is already there
            penalties.merge(Lane(vehicle.position, direction), penalty, Int::plus)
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
