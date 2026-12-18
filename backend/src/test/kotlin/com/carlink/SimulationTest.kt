package com.carlink

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val DT = 0.05

class SimulationTest {

    private val map = CityMap()
    private val simulation = Simulation(map)
    private val car = simulation.car
    private val first = simulation.ambulances[0]
    private val second = simulation.ambulances[1]
    @Test
    fun `the ambulance always arrives right next to the car`() {
        repeat(100) { run ->
            drive(Random.nextInt(1, 10).toDouble())
            val job = simulation.startEmergency()!!
            val routes = job.searches.mapValues { (_, search) ->
                PathResponse(shortestPath(search.start, job.goal), 0)
            }
            simulation.dispatch(job.emergencyId, routes)

            var seconds = 0.0
            while (simulation.snapshot().emergency!!.status != EmergencyStatus.ARRIVED) {
                simulation.step(DT)
                seconds += DT
                assertTrue(seconds < 90, "run $run: ambulance never arrived\n${describe()}")
            }
            val arrived = simulation.ambulances.first { it.status == AmbulanceStatus.ARRIVED }
            // Measured on the map: through a tight turn the gap can reach over two cells
            val gap = arrived.pose().point - car.pose().point
            assertTrue(hypot(gap.x, gap.y) < 1.2, "run $run: stopped ${hypot(gap.x, gap.y)} cells away")
            simulation.reset()
        }
    }

    @Test
    fun `the ambulance with the cheaper route is dispatched`() {
        val job = simulation.startEmergency()!!
        val path = shortestPath(first.position, job.goal)
        val other = shortestPath(second.position, job.goal)

        simulation.dispatch(
            job.emergencyId,
            mapOf(first.id to PathResponse(path, 0, cost = 50), second.id to PathResponse(other, 0, cost = 40)),
        )

        assertEquals(second.id, simulation.snapshot().emergency!!.assignedAmbulanceId)
    }

    @Test
    fun `a new route is taken only if it is clearly better`() {
        simulation.selectAlgorithm(Algorithm.A_STAR_TRAFFIC)
        val job = simulation.startEmergency()!!
        val routes = job.searches.mapValues { (_, search) -> PathResponse(shortestPath(search.start, job.goal), 0) }
        simulation.dispatch(job.emergencyId, routes)
        val ambulance = simulation.ambulances.first { it.status == AmbulanceStatus.RESPONDING }
        val route = ambulance.path.toList()
        val oldCost = route.size - 2
        val start = ambulance.path[1]
        val detour = listOf(start, Position(1, 12))
        val reroute = RerouteJob(job.emergencyId, start, job.goal, emptyMap())

        simulation.applyReroute(reroute, PathResponse(detour, 0, cost = oldCost - 1))
        assertEquals(route, ambulance.path.toList())

        simulation.applyReroute(reroute, PathResponse(detour, 0, cost = 1))
        assertEquals(listOf(ambulance.position, start, Position(1, 12)), ambulance.path.toList())
    }

    @Test
    fun `new traffic on the route asks for a new one`() {
        simulation.selectAlgorithm(Algorithm.A_STAR_TRAFFIC)
        simulation.setTrafficCount(0)
        place(second, x = 20, y = 14, dx = 1) // far away from everything
        val job = simulation.startEmergency()!!
        place(first, x = 1, y = 1, dx = 1, Position(2, 1))
        val straight = (2..12).map { Position(it, 1) }
        simulation.dispatch(
            job.emergencyId,
            mapOf(first.id to PathResponse(straight, 0, cost = 1), second.id to PathResponse(null, 0)),
        )
        assertEquals(null, simulation.rerouteJob()) // nothing has changed yet

        place(second, x = 10, y = 1, dx = 1) // a slow vehicle appears on the route

        val reroute = simulation.rerouteJob()!!
        assertEquals(SLOW_PENALTY, reroute.penalties[Lane(Position(10, 1), Position(1, 0))])
    }

    @Test
    fun `every vehicle makes its own lane more expensive`() {
        place(second, x = 3, y = 1, dx = 1)
        place(first, x = 3, y = 1, dx = 1)

        val penalties = trafficPenalties(map, listOf(first, second))

        assertEquals(2 * SLOW_PENALTY, penalties[Lane(Position(3, 1), Position(1, 0))])
        assertEquals(null, penalties[Lane(Position(3, 1), Position(-1, 0))]) // oncoming lane
    }

    @Test
    fun `the number of traffic cars can be changed at any time`() {
        assertEquals(15, simulation.traffic.size)

        simulation.setTrafficCount(50)
        assertEquals(50, simulation.traffic.size)
        assertEquals(53, (simulation.traffic.map { it.position } + simulation.ambulances.map { it.position } + car.position).toSet().size)

        simulation.setTrafficCount(0)
        assertEquals(0, simulation.traffic.size)
    }

    @Test
    fun `a traffic car gets a new route after reaching its destination`() {
        val visited = mutableSetOf<Position>()
        simulation.setTrafficCount(1)
        repeat((300 / DT).toInt()) {
            simulation.step(DT)
            val traffic = simulation.traffic.single()
            visited.add(traffic.position)
            assertTrue(traffic.path.size >= 2)
        }
        assertTrue(visited.size > 60, "only ${visited.size} cells in 5 minutes")
    }

    @Test
    fun `full traffic keeps flowing without driving through each other`() {
        simulation.setTrafficCount(50)
        var tooClose = 0
        var longestStand = 0.0
        var speedSum = 0.0
        val steps = (600 / DT).toInt()
        repeat(steps) {
            simulation.step(DT)
            val all = simulation.traffic + simulation.ambulances + car
            speedSum += simulation.traffic.sumOf { it.speed } / 50
            longestStand = maxOf(longestStand, all.maxOf { it.waiting })
            tooClose += countTooClose(all)
        }
        val average = speedSum / steps
        println("average speed $average, longest stand $longestStand s, relocated ${simulation.relocations}, too close $tooClose")
        assertEquals(0, tooClose)
        assertTrue(longestStand < 30, "a vehicle stood for $longestStand s")
        assertTrue(average > 0.6, "average speed only $average")
        assertTrue(simulation.relocations < 100)
    }

    @Test
    fun `the ambulance gets through full traffic`() {
        simulation.setTrafficCount(50)
        repeat(30) { run ->
            drive(Random.nextInt(1, 10).toDouble())
            val job = simulation.startEmergency()!!
            simulation.dispatch(job.emergencyId, job.searches.mapValues { (_, search) ->
                PathResponse(shortestPath(search.start, job.goal), 0)
            })

            var seconds = 0.0
            while (simulation.snapshot().emergency!!.status != EmergencyStatus.ARRIVED) {
                simulation.step(DT)
                seconds += DT
                assertTrue(seconds < 120, "run $run: ambulance never arrived\n${describe()}")
            }
            simulation.reset()
        }
    }

    @Test
    fun `no vehicle enters a roadblock`() {
        simulation.setTrafficCount(30)
        val blocks = listOf(Position(4, 1), Position(7, 4), Position(10, 6), Position(13, 12), Position(20, 14))
        drive(5.0)
        val set = blocks.filter { simulation.toggleRoadblock(it) }
        drive(2.0) // whoever was just about to drive in has stopped or turned around

        repeat((120 / DT).toInt()) {
            simulation.step(DT)
            val all = simulation.traffic + simulation.ambulances + car
            assertTrue(all.none { it.position in set }, "a vehicle drove into a roadblock")
        }
    }

    @Test
    fun `a roadblock on the route asks for a new one, with every algorithm`() {
        simulation.setTrafficCount(0)
        val (ambulance, job) = sendAlongTopRoad()
        assertEquals(null, simulation.rerouteJob())

        assertTrue(simulation.toggleRoadblock(Position(9, 1)))

        val reroute = simulation.rerouteJob()!!
        assertEquals(job.algorithm, reroute.algorithm)
        assertEquals('#', reroute.rows[1][9])
        val detour = shortestPath(reroute.start, reroute.goal)
        assertTrue(simulation.applyReroute(reroute, PathResponse(detour, 0)))
        assertTrue(Position(9, 1) !in ambulance.path)
    }

    @Test
    fun `without any route it says so, waits and tries again`() {
        simulation.setTrafficCount(0)
        val (ambulance, _) = sendAlongTopRoad()
        simulation.toggleRoadblock(Position(9, 1))

        simulation.applyReroute(simulation.rerouteJob()!!, PathResponse(null, 0))
        assertEquals(EmergencyStatus.NO_ROUTE, simulation.snapshot().emergency!!.status)
        assertEquals(null, simulation.rerouteJob()) // nothing new to search
        drive(10.0)
        assertTrue(ambulance.position.x < 9, "drove through the roadblock")

        simulation.toggleRoadblock(Position(9, 1)) // open again
        val again = simulation.rerouteJob()!!
        simulation.applyReroute(again, PathResponse(shortestPath(again.start, again.goal), 0))
        assertEquals(EmergencyStatus.EN_ROUTE, simulation.snapshot().emergency!!.status)
    }

    @Test
    fun `after no route at the start it searches again when a roadblock changes`() {
        val job = simulation.startEmergency()!!
        simulation.dispatch(job.emergencyId, job.searches.mapValues { PathResponse(null, 0) })
        assertEquals(null, simulation.retryJob())

        assertTrue(simulation.toggleRoadblock(Position(9, 14)))

        assertEquals(job.emergencyId, simulation.retryJob()!!.emergencyId)
    }

    @Test
    fun `reset removes the roadblocks`() {
        simulation.toggleRoadblock(Position(4, 1))
        simulation.reset()
        assertTrue(map.roadblocks.isEmpty())
    }

    /** Ambulance 1 drives east along the top road to the car far to the right. */
    private fun sendAlongTopRoad(): Pair<Ambulance, DispatchJob> {
        place(car, x = 20, y = 1, dx = 1)
        place(second, x = 3, y = 14, dx = 1)
        place(first, x = 1, y = 1, dx = 1, Position(2, 1))
        val job = simulation.startEmergency()!!
        val path = (2..20).map { Position(it, 1) }
        simulation.dispatch(
            job.emergencyId,
            mapOf(first.id to PathResponse(path, 0, cost = 1), second.id to PathResponse(null, 0)),
        )
        return first to job
    }

    /** Pairs in the same lane of the same cell that are clearly closer than a car is long. */
    private fun countTooClose(all: List<Vehicle>): Int {
        var count = 0
        for ((i, a) in all.withIndex()) for (b in all.drop(i + 1)) {
            if (a.position == b.position && a.direction == b.direction &&
                a.curve.turn != Turn.BACK && b.curve.turn != Turn.BACK && abs(a.s - b.s) < 0.45
            ) count++
        }
        return count
    }

    private fun describe() = (simulation.ambulances + car).joinToString("\n") {
        "${it.id} cell=${it.position} dir=${it.direction} s=${it.s} v=${it.speed} wait=${it.waiting} path=${it.path.toList()}"
    }

    private fun drive(seconds: Double) = repeat((seconds / DT).toInt()) { simulation.step(DT) }

    private fun place(vehicle: Vehicle, x: Int, y: Int, dx: Int, next: Position? = null) {
        vehicle.place(Position(x, y), Position(dx, 0))
        if (next != null) {
            vehicle.path.add(next)
            vehicle.shapeCurve()
        }
    }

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
