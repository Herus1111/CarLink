package com.carlink

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SimulationTest {

    private val map = CityMap()
    private val simulation = Simulation(map)
    private val car = simulation.car
    private val first = simulation.ambulances[0]
    private val second = simulation.ambulances[1]
    private val vehicles = listOf(car, first, second)

    @Test
    fun `waits behind a standing vehicle in the same lane`() {
        simulation.startEmergency() // the car stands
        place(car, x = 4, y = 1, dx = 1)
        sendAlong(first, listOf(Position(3, 1), Position(4, 1), Position(5, 1), Position(6, 1)))
        place(first, x = 2, y = 1, dx = 1)
        place(second, x = 3, y = 1, dx = 1)
        second.cooldown = 1000 // keeps the other ambulance standing

        repeat(5) { simulation.step() }

        assertEquals(Position(2, 1), first.position)
    }

    @Test
    fun `oncoming traffic does not block`() {
        simulation.startEmergency()
        sendAlong(first, listOf(Position(3, 1), Position(4, 1), Position(5, 1)))
        place(first, x = 2, y = 1, dx = 1)
        place(second, x = 3, y = 1, dx = -1)
        second.cooldown = 1000

        simulation.step()

        assertEquals(Position(3, 1), first.position)
    }

    @Test
    fun `nobody is blocked forever while patrolling`() {
        val lastMove = IntArray(vehicles.size)
        var before = vehicles.map { it.position }
        for (tick in 1..50_000) {
            simulation.step()
            assertNoSharedLane()
            vehicles.forEachIndexed { i, vehicle ->
                if (vehicle.position != before[i]) lastMove[i] = tick
                assertTrue(tick - lastMove[i] < 60, "${vehicle.id} is stuck at ${vehicle.position}")
            }
            before = vehicles.map { it.position }
        }
    }

    @Test
    fun `the ambulance always arrives right next to the car`() {
        repeat(2_000) { run ->
            repeat(Random.nextInt(1, 100)) { simulation.step() }
            val job = simulation.startEmergency()!!
            val routes = job.ambulanceStarts.mapValues { (_, start) -> PathResponse(shortestPath(start, job.goal), 0) }
            simulation.dispatch(job.emergencyId, routes)

            var ticks = 0
            while (simulation.snapshot().emergency!!.status != EmergencyStatus.ARRIVED) {
                simulation.step()
                assertNoSharedLane()
                assertTrue(++ticks < 500, "run $run: ambulance never arrived")
            }
            val arrived = simulation.ambulances.first { it.status == AmbulanceStatus.ARRIVED }
            assertTrue(distance(arrived.position, car.position) <= 1)
            simulation.reset()
        }
    }

    private fun place(vehicle: Vehicle, x: Int, y: Int, dx: Int) {
        vehicle.position = Position(x, y)
        vehicle.heading = Position(dx, 0)
    }

    private fun sendAlong(ambulance: Ambulance, route: List<Position>) {
        ambulance.status = AmbulanceStatus.RESPONDING
        ambulance.route.addAll(route)
    }

    private fun assertNoSharedLane() {
        for (a in vehicles) for (b in vehicles) {
            if (a === b || a.position != b.position || a.heading == null) continue
            assertTrue(a.heading != b.heading, "${a.id} and ${b.id} share a lane at ${a.position}")
            assertTrue(!map.isIntersection(a.position), "two vehicles in the intersection ${a.position}")
        }
    }

    private fun distance(a: Position, b: Position) = kotlin.math.abs(a.x - b.x) + kotlin.math.abs(a.y - b.y)

    /** A small breadth-first search, so the test does not need the Python service. */
    private fun shortestPath(start: Position, goal: Position): List<Position> {
        val paths = ArrayDeque(listOf(listOf(start)))
        val seen = mutableSetOf(start)
        while (paths.isNotEmpty()) {
            val path = paths.removeFirst()
            if (path.last() == goal) return path
            for (next in map.roadNeighbors(path.last())) {
                if (seen.add(next)) paths.add(path + next)
            }
        }
        error("no path")
    }
}
