package com.carlink

import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * Asks for a new route if a roadblock is on the way, or if the traffic-aware ambulance could be faster.
 * The HTTP call happens here, outside the lock of the simulation.
 */
@Component
class RerouteLoop(
    private val controller: EmergencyController,
    private val simulation: Simulation,
    private val pathfinding: PathfindingClient,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(fixedDelay = 400)
    fun reroute() {
        simulation.retryJob()?.let { controller.dispatch(it) }

        val job = simulation.rerouteJob() ?: return
        try {
            val response = pathfinding.findPath(job.algorithm, job.rows, job.start, job.goal, job.penalties)
            if (simulation.applyReroute(job, response)) log.info("New route from {}", job.start)
        } catch (e: Exception) {
            log.warn("Rerouting failed, keeping the old route: {}", e.message)
        }
    }
}
