package com.carlink

import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.web.socket.CloseStatus
import org.springframework.web.socket.TextMessage
import org.springframework.web.socket.WebSocketSession
import org.springframework.web.socket.handler.TextWebSocketHandler
import java.io.IOException
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Plain WebSocket endpoint (no STOMP). Every connected browser gets
 * the map once and then the state of the simulation on every tick.
 */
@Component
class LiveUpdatesHandler(
    private val map: CityMap,
    private val simulation: Simulation,
    private val objectMapper: ObjectMapper,
) : TextWebSocketHandler() {

    private val log = LoggerFactory.getLogger(javaClass)
    private val sessions = CopyOnWriteArraySet<WebSocketSession>()

    override fun afterConnectionEstablished(session: WebSocketSession) {
        // Holding the lock makes a broadcast wait, so the map is always the first message
        synchronized(session) {
            sessions.add(session)
            send(session, MapMessage(width = map.width, height = map.height, rows = map.rows))
            send(session, simulation.snapshot())
        }
    }

    override fun afterConnectionClosed(session: WebSocketSession, status: CloseStatus) {
        sessions.remove(session)
    }

    fun broadcast(message: Any) {
        for (session in sessions) {
            send(session, message)
        }
    }

    private fun send(session: WebSocketSession, message: Any) {
        val json = objectMapper.writeValueAsString(message)
        // A WebSocketSession must not be written to from two threads at the same time
        synchronized(session) {
            try {
                if (session.isOpen) session.sendMessage(TextMessage(json))
            } catch (e: IOException) {
                log.debug("Dropping WebSocket session {}: {}", session.id, e.message)
                sessions.remove(session)
            }
        }
    }
}
