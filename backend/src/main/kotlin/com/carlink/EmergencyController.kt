package com.carlink

import org.slf4j.LoggerFactory
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** The two buttons of the cockpit ("Simulate emergency", "Reset") and the controls of the dispatcher. */
@RestController
@RequestMapping("/api")
class EmergencyController(
    private val simulation: Simulation,
    private val pathfinding: PathfindingClient,
    private val handler: LiveUpdatesHandler,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @PostMapping("/emergency")
    fun simulateEmergency() {
        val job = simulation.startEmergency() ?: return // already running
        // Show the eCall on the dispatch page right away, the routes follow in a moment
        handler.broadcast(simulation.snapshot())
        dispatch(job)
    }

    /** Also used to try again after "no route". */
    fun dispatch(job: DispatchJob) {
        try {
            // One search per ambulance, from the ambulance to the car, by road
            val routes = job.searches.mapValues { (_, search) ->
                pathfinding.findPath(job.algorithm, job.rows, search.start, job.goal, search.penalties)
            }
            simulation.dispatch(job.emergencyId, routes)
        } catch (e: Exception) {
            log.error("Pathfinding failed", e)
            simulation.failDispatch(job.emergencyId, "Pathfinding service is not available")
        }
        handler.broadcast(simulation.snapshot())
    }

    @PostMapping("/algorithm")
    fun selectAlgorithm(@RequestParam name: Algorithm) {
        simulation.selectAlgorithm(name)
        handler.broadcast(simulation.snapshot())
    }

    @PostMapping("/traffic")
    fun setTraffic(@RequestParam count: Int) {
        simulation.setTrafficCount(count)
        handler.broadcast(simulation.snapshot())
    }

    @PostMapping("/roadblock")
    fun toggleRoadblock(@RequestParam x: Int, @RequestParam y: Int) {
        if (simulation.toggleRoadblock(Position(x, y))) handler.broadcast(simulation.snapshot())
    }

    @PostMapping("/reset")
    fun reset() {
        simulation.reset()
        handler.broadcast(simulation.snapshot())
    }
}
