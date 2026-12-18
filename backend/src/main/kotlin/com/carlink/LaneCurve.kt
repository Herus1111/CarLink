package com.carlink

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** A point on the map in cells. A whole number is the middle of a cell. */
data class Point(val x: Double, val y: Double) {
    operator fun plus(other: Point) = Point(x + other.x, y + other.y)
    operator fun minus(other: Point) = Point(x - other.x, y - other.y)
    operator fun times(factor: Double) = Point(x * factor, y * factor)
}

/** Where a vehicle is and where its nose points (radians, 0 = east, clockwise on the screen). */
data class Pose(val point: Point, val angle: Double)

enum class Turn { STRAIGHT, LEFT, RIGHT, BACK }

/** Distance of the right-hand lane from the middle of the road, in cells. */
private const val LANE = 0.25
private const val SAMPLES = 20

/**
 * The line a vehicle drives through one cell: a cubic Bézier curve from p0 to p3,
 * pulled towards c1 and c2. A straight road, a turn and a U-turn are all such curves.
 */
class LaneCurve(
    private val p0: Point,
    private val c1: Point,
    private val c2: Point,
    private val p3: Point,
    val turn: Turn,
) {
    // lengths[i] = length of the curve from the start to t = i / SAMPLES
    private val lengths = DoubleArray(SAMPLES + 1)

    init {
        var previous = p0
        for (i in 1..SAMPLES) {
            val point = point(i.toDouble() / SAMPLES)
            lengths[i] = lengths[i - 1] + hypot(point.x - previous.x, point.y - previous.y)
            previous = point
        }
    }

    val length: Double = lengths[SAMPLES]

    /** Position and direction after driving [distance] along the curve. */
    fun pose(distance: Double): Pose {
        val d = distance.coerceIn(0.0, length)
        val i = (1..SAMPLES).first { lengths[it] >= d }
        val t = (i - 1 + (d - lengths[i - 1]) / (lengths[i] - lengths[i - 1])) / SAMPLES
        val tangent = tangent(t)
        return Pose(point(t), atan2(tangent.y, tangent.x))
    }

    private fun point(t: Double): Point {
        val u = 1 - t
        return p0 * (u * u * u) + c1 * (3 * u * u * t) + c2 * (3 * u * t * t) + p3 * (t * t * t)
    }

    /** The derivative of the curve: it points where the vehicle is heading. */
    private fun tangent(t: Double): Point {
        val u = 1 - t
        return (c1 - p0) * (3 * u * u) + (c2 - c1) * (6 * u * t) + (p3 - c2) * (3 * t * t)
    }
}

private fun Position.toPoint() = Point(x.toDouble(), y.toDouble())

/** Shift to the right-hand lane (y points down on the screen). */
private fun laneOffset(direction: Position) = Point(-direction.y * LANE, direction.x * LANE)

fun turnOf(from: Position, to: Position): Turn {
    // The sign of the cross product says on which side the new direction is
    val cross = from.x * to.y - from.y * to.x
    return when {
        cross > 0 -> Turn.RIGHT
        cross < 0 -> Turn.LEFT
        from == to -> Turn.STRAIGHT
        else -> Turn.BACK
    }
}

/** The curve through [cell] for a vehicle that enters in direction [from] and leaves in direction [to]. */
fun laneCurve(cell: Position, from: Position, to: Position): LaneCurve {
    val middle = cell.toPoint()
    val p0 = middle - from.toPoint() * 0.5 + laneOffset(from)
    val p3 = middle + to.toPoint() * 0.5 + laneOffset(to)
    return when (val turn = turnOf(from, to)) {
        Turn.STRAIGHT -> LaneCurve(p0, p0 + (p3 - p0) * (1.0 / 3), p0 + (p3 - p0) * (2.0 / 3), p3, turn)
        Turn.BACK -> LaneCurve(p0, p0 + from.toPoint() * 0.8, p3 + from.toPoint() * 0.8, p3, turn)
        else -> {
            // Both ends are pulled towards the point where the two lanes cross
            val corner = middle + laneOffset(from) + laneOffset(to)
            LaneCurve(p0, p0 + (corner - p0) * (2.0 / 3), p3 + (corner - p3) * (2.0 / 3), p3, turn)
        }
    }
}

// The length of the curve through a cell depends only on the kind of turn
private val LENGTHS: Map<Turn, Double> =
    listOf(Position(1, 0), Position(0, -1), Position(0, 1), Position(-1, 0)).associate { to ->
        turnOf(Position(1, 0), to) to laneCurve(Position(0, 0), Position(1, 0), to).length
    }

fun laneLength(turn: Turn): Double = LENGTHS.getValue(turn)

/** Turning around in the middle of a cell: from where the vehicle is now into the opposite lane. */
fun turnAroundCurve(now: Pose, cell: Position, newDirection: Position): LaneCurve {
    val forward = Point(-newDirection.x.toDouble(), -newDirection.y.toDouble()) // the old direction
    // The curve starts exactly the way the vehicle points now, so the angle does not jump
    val heading = Point(cos(now.angle), sin(now.angle))
    val end = cell.toPoint() + newDirection.toPoint() * 0.5 + laneOffset(newDirection)
    return LaneCurve(now.point, now.point + heading * 0.25, end + forward * 0.45, end, Turn.BACK)
}
