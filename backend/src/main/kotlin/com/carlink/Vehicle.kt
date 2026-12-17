package com.carlink

enum class AmbulanceStatus { PATROLLING, RESPONDING, ARRIVED }

/**
 * Something that drives along the roads. "open" allows subclasses (Kotlin classes are final by default).
 *
 * [path] are the cells ahead, path[0] is the one the vehicle is in. [direction] is the direction it
 * entered that cell with, for example (1, 0) = east. [curve] is the line through that cell and
 * [s] is how far the vehicle has driven on it.
 */
open class Vehicle(val id: String, var maxSpeed: Double) {
    val path = ArrayDeque<Position>()
    var direction = Position(1, 0)
    lateinit var curve: LaneCurve // lateinit: set by place(), before anyone reads it
    var s = 0.0
    var speed = 0.0 // cells per second

    var waiting = 0.0 // seconds the vehicle has been standing
    var replanned = false // already tried another way while waiting
    var crashed = false

    val position: Position get() = path.first()

    /** Puts the vehicle standing into the middle of a cell. */
    fun place(cell: Position, direction: Position) {
        path.clear()
        path.add(cell)
        this.direction = direction
        shapeCurve()
        s = curve.length / 2
        speed = 0.0
        waiting = 0.0
        replanned = false
        crashed = false
    }

    /** The direction with which the vehicle will enter path[k]. */
    fun directionAt(k: Int): Position = if (k == 0) direction else path[k] - path[k - 1]

    fun turnAt(k: Int): Turn =
        if (k == 0) curve.turn
        else if (k + 1 < path.size) turnOf(directionAt(k), directionAt(k + 1))
        else Turn.STRAIGHT

    /** Call when the current cell or the next one has changed. */
    fun shapeCurve() {
        val out = if (path.size > 1) path[1] - path[0] else direction
        curve = laneCurve(path[0], direction, out)
    }

    fun pose(): Pose = curve.pose(s)
}

/** One of the other cars in the city. */
class TrafficCar(id: String) : Vehicle(id, DrivingConfig.TRAFFIC_SPEED)

class Ambulance(id: String) : Vehicle(id, DrivingConfig.PATROL_SPEED) {
    var status = AmbulanceStatus.PATROLLING
        // A custom setter: the top speed follows the status automatically
        set(value) {
            field = value
            maxSpeed =
                if (value == AmbulanceStatus.RESPONDING) DrivingConfig.RESPONDING_SPEED
                else DrivingConfig.PATROL_SPEED
        }
}
