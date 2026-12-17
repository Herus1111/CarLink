package com.carlink

import org.springframework.stereotype.Component

data class Position(val x: Int, val y: Int) {
    // "operator" lets us write a + b and a - b for positions and directions
    operator fun plus(other: Position) = Position(x + other.x, y + other.y)
    operator fun minus(other: Position) = Position(x - other.x, y - other.y)
}

/**
 * The city as a grid of cells. '.' is a road, '#' is a building.
 * x is the column (left to right), y is the row (top to bottom).
 */
@Component
class CityMap {

    val rows: List<String> = listOf(
        "########################",
        "#......................#",
        "#.#####.#####.########.#",
        "#.#####.#####.########.#",
        "#.#####.#####.########.#",
        "#.#####.#####.########.#",
        "#......................#",
        "#.#####.##########.###.#",
        "#.#####.##########.###.#",
        "#.#####.##########.###.#",
        "#......................#",
        "#.#####.#####.####.###.#",
        "#.#####.#####.####.###.#",
        "#.#####.#####.####.###.#",
        "#......................#",
        "########################",
    )

    val width: Int = rows[0].length
    val height: Int = rows.size

    init {
        require(rows.all { it.length == width }) { "All map rows must have the same length" }
    }

    // Hier wird überprüft, ob es sich bei dem Feld um eine Straße handelt:
    fun isRoad(position: Position): Boolean =
        position.x in 0 until width &&
            position.y in 0 until height &&
            rows[position.y][position.x] == '.'

    /** Road cells directly up, down, left and right of the given cell. */
    fun roadNeighbors(position: Position): List<Position> =
        listOf(
            Position(position.x, position.y - 1),
            Position(position.x, position.y + 1),
            Position(position.x - 1, position.y),
            Position(position.x + 1, position.y),
        ).filter { isRoad(it) }

    /** A cell where three or four roads meet. */
    fun isIntersection(position: Position): Boolean = roadNeighbors(position).size > 2
}
