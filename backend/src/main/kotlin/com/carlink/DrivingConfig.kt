package com.carlink

/**
 * All numbers that decide how vehicles drive, in one place.
 * Distances are in grid cells, times in seconds. 1 cell per second is shown as 18 km/h.
 */
object DrivingConfig {
    // Top speed on a straight road, cells per second
    const val CAR_SPEED = 2.5
    const val PATROL_SPEED = 1.25
    const val RESPONDING_SPEED = 5.0
    const val TRAFFIC_SPEED = 2.0

    // How fast the speed may change, cells per second per second
    const val ACCELERATION = 2.5
    const val BRAKING = 4.0 // used to plan: "start braking here"
    const val HARD_BRAKING = 10.0 // the most a vehicle can do

    // The sharper the turn, the slower
    const val LEFT_TURN_SPEED = 1.4 // wide curve
    const val RIGHT_TURN_SPEED = 0.9 // tight curve
    const val U_TURN_SPEED = 0.6

    /** The turn speed is reached this far before the turn begins. */
    const val TURN_MARGIN = 0.15

    /** Smallest distance between the middles of two vehicles in the same lane. */
    const val MIN_GAP = 0.65

    /** A vehicle stops this far before an intersection it may not enter yet. */
    const val STOP_MARGIN = 0.3

    /** An ambulance with blue lights claims the intersections this many cells ahead. */
    const val PRIORITY_DISTANCE = 6.0

    const val KMH_PER_CELL_PER_SECOND = 18.0
}
