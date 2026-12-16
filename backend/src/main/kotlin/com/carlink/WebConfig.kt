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

/** Drives the simulation: one tick every 200 ms, then sends the new state to all browsers. */
@Component
class SimulationLoop(
    private val simulation: Simulation,
    private val handler: LiveUpdatesHandler,
) {
    @Scheduled(fixedRate = 200)
    fun tick() {
        simulation.step()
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
