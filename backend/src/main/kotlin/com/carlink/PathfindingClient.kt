package com.carlink

import org.springframework.beans.factory.annotation.Value
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.body

/** Request and response of POST /path in the Python service (see pathfinding/main.py). */
data class PathRequest(
    val algorithm: String,
    val rows: List<String>,
    val start: Position,
    val goal: Position,
    val penalties: List<Penalty>,
)

data class Penalty(val x: Int, val y: Int, val dx: Int, val dy: Int, val cost: Int)

data class PathResponse(val path: List<Position>?, val visited: Int, val cost: Int? = null, val timeMs: Double = 0.0)

/** Calls the Python pathfinding service over HTTP. */
@Component
class PathfindingClient(
    builder: RestClient.Builder,
    @Value("\${pathfinding.url}") baseUrl: String,
) {
    private val restClient: RestClient = builder
        .baseUrl(baseUrl)
        .requestFactory(
            SimpleClientHttpRequestFactory().apply {
                setConnectTimeout(2000)
                setReadTimeout(5000)
            },
        )
        .build()

    fun findPath(
        algorithm: Algorithm,
        rows: List<String>,
        start: Position,
        goal: Position,
        penalties: Map<Lane, Int>,
    ): PathResponse =
        restClient.post()
            .uri("/path")
            .body(
                PathRequest(
                    algorithm = algorithm.id,
                    rows = rows,
                    start = start,
                    goal = goal,
                    penalties = penalties.map { (lane, cost) ->
                        Penalty(lane.cell.x, lane.cell.y, lane.heading.x, lane.heading.y, cost)
                    },
                ),
            )
            .retrieve()
            .body<PathResponse>()
            ?: throw IllegalStateException("Empty answer from the pathfinding service")
}
