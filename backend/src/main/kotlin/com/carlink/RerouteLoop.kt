package com.carlink

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * Every two ticks, asks for a better route if the traffic-aware ambulance is on its way.
 * The HTTP call happens here, outside the lock of the simulation.
 */
@Component
class RerouteLoop(
    private val map: CityMap,
    private val simulation: Simulation,
    private val pathfinding: PathfindingClient,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(fixedDelay = 400)
    fun reroute() {
        val job = simulation.rerouteJob() ?: return
        try {
            val response = pathfinding.findPath(Algorithm.A_STAR_TRAFFIC, map.rows, job.start, job.goal, job.penalties)
            if (simulation.applyReroute(job, response)) log.info("Rerouted because of traffic at {}", job.start)
        } catch (e: Exception) {
            log.warn("Rerouting failed, keeping the old route: {}", e.message)
        }
    }
}
