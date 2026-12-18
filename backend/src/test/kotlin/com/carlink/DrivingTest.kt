package com.carlink

import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val DT = 0.05

/** Speed before turns and distance between vehicles. */
class DrivingTest {

    private val map = CityMap()
    private val road = Road(map)

    // The top road of the map: straight from (1,1) to (22,1), corner at (22,1) going south
    private fun vehicle(id: String, x: Int, speed: Double = DrivingConfig.CAR_SPEED): Vehicle {
        val vehicle = Vehicle(id, speed)
        vehicle.place(Position(x, 1), Position(1, 0))
        for (next in x + 1..22) vehicle.path.add(Position(next, 1))
        for (y in 2..6) vehicle.path.add(Position(22, y))
        vehicle.shapeCurve()
        return vehicle
    }

    /** The same steps as in Simulation.drive, without everything else. */
    private fun move(vehicle: Vehicle, others: List<Vehicle>) {
        val limit = road.limitFor(vehicle, others, goal = null)
        val distance = minOf(nextSpeed(vehicle.speed, limit.speed, DT) * DT, limit.room)
        vehicle.speed = distance / DT
        vehicle.s += distance
        while (vehicle.s >= vehicle.curve.length && vehicle.path.size > 1) {
            vehicle.s -= vehicle.curve.length
            val left = vehicle.path.removeFirst()
            vehicle.direction = vehicle.position - left
            vehicle.shapeCurve()
        }
        road.releaseBehind(vehicle)
    }

    @Test
    fun `the allowed speed follows the braking curve`() {
        assertEquals(1.0, speedToReach(1.0, 0.0))
        assertEquals(3.0, speedToReach(1.0, 1.0)) // 1² + 2 · 4 · 1 = 9
        assertTrue(speedToReach(0.9, 2.0) < speedToReach(1.4, 2.0))
    }

    @Test
    fun `the sharper the turn the slower`() {
        assertEquals(null, turnSpeed(Turn.STRAIGHT))
        assertTrue(turnSpeed(Turn.LEFT)!! > turnSpeed(Turn.RIGHT)!!)
        assertTrue(turnSpeed(Turn.RIGHT)!! > turnSpeed(Turn.BACK)!!)
    }

    @Test
    fun `brakes smoothly before a turn and accelerates again after it`() {
        val car = vehicle("car", x = 16)
        var previous = 0.0
        var topSpeed = 0.0
        var speedInTurn = 0.0
        while (car.position != Position(22, 4)) {
            move(car, listOf(car))
            // No jumps: the speed never changes faster than the car can
            assertTrue(abs(car.speed - previous) <= DrivingConfig.HARD_BRAKING * DT + 1e-9)
            previous = car.speed
            if (car.position.y == 1) topSpeed = maxOf(topSpeed, car.speed)
            if (car.position == Position(22, 1)) speedInTurn = maxOf(speedInTurn, car.speed)
        }
        assertEquals(DrivingConfig.CAR_SPEED, topSpeed, 0.01)
        assertTrue(speedInTurn <= DrivingConfig.RIGHT_TURN_SPEED + 0.1, "was $speedInTurn in the turn")
        assertTrue(car.speed > 2.0, "did not accelerate again: ${car.speed}")
    }

    @Test
    fun `keeps full speed on a straight road`() {
        val car = vehicle("car", x = 2)
        repeat(40) { move(car, listOf(car)) }

        repeat(40) {
            move(car, listOf(car))
            assertEquals(DrivingConfig.CAR_SPEED, car.speed, 1e-9)
        }
    }

    @Test
    fun `stops behind a standing vehicle with a gap`() {
        val follower = vehicle("a", x = 2)
        val standing = vehicle("b", x = 6)

        repeat(200) { move(follower, listOf(follower, standing)) }

        val gap = standing.pose().point.x - follower.pose().point.x
        assertEquals(0.0, follower.speed, 0.01)
        assertEquals(DrivingConfig.MIN_GAP, gap, 0.1)
        assertTrue(gap >= DrivingConfig.MIN_GAP - 1e-9)
    }

    @Test
    fun `slows down to the speed of a slower vehicle and never gets too close`() {
        // From x = 14 to the corner there is no intersection
        val follower = vehicle("a", x = 14)
        val slow = vehicle("b", x = 17, speed = 1.0)
        val both = listOf(follower, slow)

        repeat(60) {
            move(slow, both)
            move(follower, both)
            assertTrue(slow.pose().point.x - follower.pose().point.x >= DrivingConfig.MIN_GAP - 0.01)
        }
        assertEquals(1.0, follower.speed, 0.2)
    }

    @Test
    fun `measures the distance through a tight turn correctly`() {
        // Drives north, turns right in the intersection (7,1); the standing vehicle is just behind the turn
        val follower = Vehicle("a", 2.0).apply {
            place(Position(7, 2), Position(0, -1))
            path.add(Position(7, 1))
            path.add(Position(8, 1))
            path.add(Position(9, 1))
            shapeCurve()
        }
        val standing = vehicle("b", x = 8).apply { s = 0.1 }

        repeat(100) { move(follower, listOf(follower, standing)) }

        val gap = follower.curve.length - follower.s +
            (if (follower.position == Position(7, 2)) laneLength(Turn.RIGHT) else 0.0) + standing.s
        assertTrue(gap >= DrivingConfig.MIN_GAP - 0.01, "gap is only $gap")
    }

    @Test
    fun `oncoming traffic does not matter`() {
        val car = vehicle("a", x = 2)
        val oncoming = Vehicle("b", 1.0).apply { place(Position(4, 1), Position(-1, 0)) }

        repeat(30) { move(car, listOf(car, oncoming)) }

        assertTrue(car.pose().point.x > 4.5)
    }

    @Test
    fun `does not drive into a vehicle that is turning around`() {
        val follower = vehicle("a", x = 2)
        // Just started to turn: already counts as westbound, but is still in the eastbound lane
        val turning = Vehicle("b", 1.0).apply {
            place(Position(4, 1), Position(1, 0))
            curve = turnAroundCurve(pose(), position, Position(-1, 0))
            direction = Position(-1, 0)
            s = 0.0
        }

        repeat(100) { move(follower, listOf(follower, turning)) }

        assertTrue(turning.pose().point.x - follower.pose().point.x >= DrivingConfig.MIN_GAP - 0.01)
    }

    /** Comes from below, turns into the top road in the intersection (7,1). */
    private fun crossing(y: Int): Vehicle = Vehicle("crossing", 2.0).apply {
        place(Position(7, y), Position(0, -1))
        for (next in y - 1 downTo 1) path.add(Position(7, next))
        path.add(Position(8, 1))
        shapeCurve()
    }

    @Test
    fun `an ambulance on call takes the intersection from a car that can still stop`() {
        val ambulance = vehicle("ambulance", x = 3, speed = DrivingConfig.RESPONDING_SPEED)
        val other = crossing(y = 3)
        val both = listOf(ambulance, other)
        road.limitFor(other, both, goal = null) // the other one reserves first

        repeat(60) {
            road.givePriority(ambulance, both)
            move(ambulance, both)
            move(other, both)
            if (ambulance.position.x < 7) assertTrue(other.position.y > 1, "the other car did not wait")
        }

        assertTrue(ambulance.position.x > 8, "the ambulance is only at ${ambulance.position}")
    }

    @Test
    fun `an ambulance waits for a car that is already in the intersection`() {
        val ambulance = vehicle("ambulance", x = 5, speed = DrivingConfig.RESPONDING_SPEED)
        val inside = crossing(y = 1).apply { s = 0.1 }
        val both = listOf(ambulance, inside)
        road.occupy(inside)

        repeat(40) {
            road.givePriority(ambulance, both)
            move(ambulance, both)
        }

        assertEquals(Position(6, 1), ambulance.position)
    }

    @Test
    fun `an ambulance claims nothing behind a car in front of it`() {
        val ambulance = vehicle("ambulance", x = 3, speed = DrivingConfig.RESPONDING_SPEED)
        val inFront = vehicle("front", x = 5)
        val both = listOf(ambulance, inFront)

        road.givePriority(ambulance, both)

        // The car in front must still be able to reserve the intersection and drive on
        repeat(40) { move(inFront, both) }
        assertTrue(inFront.position.x > 7, "the car in front is stuck at ${inFront.position}")
    }

    @Test
    fun `waits at an intersection that someone else has reserved`() {
        val first = vehicle("a", x = 6) // the next cell (7,1) is an intersection
        val second = Vehicle("b", 1.0).apply {
            place(Position(7, 2), Position(0, -1))
            path.add(Position(7, 1))
            path.add(Position(8, 1))
            shapeCurve()
        }
        val both = listOf(first, second)
        road.limitFor(second, both, goal = null) // second asks first

        repeat(40) { move(first, both) }

        assertEquals(Position(6, 1), first.position)
        assertEquals(0.0, first.speed, 0.01)
    }

    @Test
    fun `the curve through a corner is tangent continuous`() {
        val east = Position(1, 0)
        val south = Position(0, 1)
        val curve = laneCurve(Position(5, 5), east, south)

        assertEquals(0.0, curve.pose(0.0).angle, 0.01)
        assertEquals(PI / 2, curve.pose(curve.length).angle, 0.01)
        var previous = curve.pose(0.0).angle
        for (i in 1..50) {
            val angle = curve.pose(curve.length * i / 50).angle
            assertTrue(abs(angle - previous) < 0.2, "the angle jumps at step $i")
            previous = angle
        }
    }
}
