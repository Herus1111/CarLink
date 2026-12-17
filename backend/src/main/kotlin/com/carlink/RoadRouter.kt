package com.carlink

/**
 * Routes for the traffic cars: a breadth-first search in Kotlin. The Python service is only
 * for the ambulances, 50 cars should not need 50 HTTP calls.
 */
object RoadRouter {

    /**
     * The cells after [from] up to [goal]. The first step may not go back to [cameFrom].
     * Null if there is no such way.
     */
    fun route(map: CityMap, from: Position, cameFrom: Position, goal: Position): List<Position>? {
        val parent = HashMap<Position, Position>()
        val queue = ArrayDeque(listOf(from))
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (current == goal) {
                // Walk back from the goal to the start and turn the list around
                return generateSequence(goal) { parent[it] }.takeWhile { it != from }.toList().reversed()
            }
            for (next in map.roadNeighbors(current)) {
                if (current == from && next == cameFrom) continue
                if (next != from && next !in parent) {
                    parent[next] = current
                    queue.add(next)
                }
            }
        }
        return null
    }
}
