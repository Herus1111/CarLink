package com.carlink

import org.springframework.beans.factory.annotation.Value
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.body

/** Request and response of POST /path in the Python service (see pathfinding/main.py). */
data class PathRequest(val algorithm: String, val rows: List<String>, val start: Position, val goal: Position)

data class PathResponse(val path: List<Position>?, val visited: Int)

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

    fun findPath(rows: List<String>, start: Position, goal: Position): PathResponse =
        restClient.post()
            .uri("/path")
            .body(PathRequest(algorithm = "astar", rows = rows, start = start, goal = goal))
            .retrieve()
            .body<PathResponse>()
            ?: throw IllegalStateException("Empty answer from the pathfinding service")
}
