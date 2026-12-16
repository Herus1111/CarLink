package com.carlink

import org.slf4j.LoggerFactory
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** The two buttons of the cockpit: "Simulate emergency" and "Reset". */
@RestController
@RequestMapping("/api")
class EmergencyController(
    private val map: CityMap,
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

        try {
            // One search per ambulance, from the ambulance to the car, by road
            val routes = job.ambulanceStarts.mapValues { (_, start) ->
                pathfinding.findPath(map.rows, start, job.goal)
            }
            simulation.dispatch(job.emergencyId, routes)
        } catch (e: Exception) {
            log.error("Pathfinding failed", e)
            simulation.failDispatch(job.emergencyId, "Pathfinding service is not available")
        }
        handler.broadcast(simulation.snapshot())
    }

    @PostMapping("/reset")
    fun reset() {
        simulation.reset()
        handler.broadcast(simulation.snapshot())
    }
}
