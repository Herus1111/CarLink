// WebSocket ermöglicht eine permanente bidirektionale Verbindung zwischen dem Browser und dem Server.

package com.carlink

import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.socket.config.annotation.EnableWebSocket
import org.springframework.web.socket.config.annotation.WebSocketConfigurer
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry

@Configuration
@EnableWebSocket
class WebSocketConfig(private val handler: LiveUpdatesHandler) : WebSocketConfigurer {
    override fun registerWebSocketHandlers(registry: WebSocketHandlerRegistry) {
        registry.addHandler(handler, "/ws").setAllowedOriginPatterns("*")
    }
}

/** Drives the simulation: one tick about every 50 ms, then sends the new state to all browsers. */
@Component
class SimulationLoop(
    private val simulation: Simulation,
    private val handler: LiveUpdatesHandler,
) {
    private var last = System.nanoTime()

    @Scheduled(fixedRate = 50)
    fun tick() {
        // Vehicles move by the time that really passed. The limit avoids jumps after a pause
        val now = System.nanoTime()
        val dt = ((now - last) / 1_000_000_000.0).coerceIn(0.001, 0.1)
        last = now
        simulation.step(dt)
        handler.broadcast(simulation.snapshot())
    }
}

/**
 * The React app decides itself what to show for /dispatch and /cockpit,
 * so the server answers these paths with the same index.html.
 */
@Controller
class FrontendController {
    @GetMapping("/dispatch", "/cockpit")
    fun index(): String = "forward:/index.html"
}
