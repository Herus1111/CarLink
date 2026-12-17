package com.carlink

import com.carlink.DrivingConfig.ACCELERATION
import com.carlink.DrivingConfig.BRAKING
import com.carlink.DrivingConfig.HARD_BRAKING
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * How fast may a vehicle be now, if it has to be down to [target] after [distance]?
 * From physics: v² = target² + 2 · braking · distance.
 */
fun speedToReach(target: Double, distance: Double): Double =
    sqrt(target * target + 2 * BRAKING * max(distance, 0.0))

/** Moves the speed towards the allowed speed, but never faster than the engine or the brakes can. */
fun nextSpeed(speed: Double, allowed: Double, dt: Double): Double =
    if (speed < allowed) {
        min(allowed, speed + ACCELERATION * dt)
    } else {
        max(allowed, speed - HARD_BRAKING * dt)
    }

/** Null on a straight piece: no limit. */
fun turnSpeed(turn: Turn): Double? = when (turn) {
    Turn.STRAIGHT -> null
    Turn.LEFT -> DrivingConfig.LEFT_TURN_SPEED
    Turn.RIGHT -> DrivingConfig.RIGHT_TURN_SPEED
    Turn.BACK -> DrivingConfig.U_TURN_SPEED
}
