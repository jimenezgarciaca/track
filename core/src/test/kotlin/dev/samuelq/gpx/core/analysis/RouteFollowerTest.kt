package dev.samuelq.gpx.core.analysis

import dev.samuelq.gpx.core.model.TrackPoint
import dev.samuelq.gpx.core.model.TrackPoints
import dev.samuelq.gpx.core.model.reversedRoute
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouteFollowerTest {

    private val metersPerDegree = 111_194.93
    private val latitude = 40.0
    private val metersPerDegreeLon = metersPerDegree * kotlin.math.cos(Math.toRadians(latitude))

    /** Metres east and north of a fixed origin. */
    private fun at(east: Double, north: Double = 0.0) =
        TrackPoint(latitude + north / metersPerDegree, -4.0 + east / metersPerDegreeLon)

    private fun route(vararg eastNorth: Pair<Double, Double>) =
        TrackPoints.of(eastNorth.map { (e, n) -> at(e, n) })

    private fun RouteFollower.go(east: Double, north: Double = 0.0): FollowStatus {
        val p = at(east, north)
        return update(p.latitude, p.longitude)
    }

    @Test
    fun progressAndRemainingAlongAStraightRoute() {
        val follower = RouteFollower(route(0.0 to 0.0, 500.0 to 0.0, 1000.0 to 0.0))
        assertEquals(1000.0, follower.totalMeters, 2.0)

        val status = follower.go(300.0, 5.0)
        assertEquals(300.0, status.alongMeters, 2.0)
        assertEquals(700.0, status.remainingMeters, 2.0)
        assertFalse(status.offRoute)
        assertFalse(status.wrongWay)
        assertFalse(status.arrived)

        assertTrue(follower.go(985.0).arrived)
    }

    @Test
    fun offRouteNeedsSeveralFixesAndClearsCloseToTheRoute() {
        val follower = RouteFollower(route(0.0 to 0.0, 1000.0 to 0.0))
        follower.go(100.0)

        assertFalse(follower.go(120.0, 80.0).offRoute)
        assertFalse(follower.go(130.0, 80.0).offRoute)
        val off = follower.go(140.0, 80.0)
        assertTrue(off.offRoute)
        assertEquals(80.0, assertNotNull(off.offRouteMeters), 2.0)
        // Progress holds where the route was left.
        assertEquals(100.0, off.alongMeters, 2.0)

        // Between the thresholds: still off.
        assertTrue(follower.go(150.0, 30.0).offRoute)
        val back = follower.go(160.0, 10.0)
        assertFalse(back.offRoute)
        assertNull(back.offRouteMeters)
        assertEquals(160.0, back.alongMeters, 2.0)
    }

    @Test
    fun oneStrayFixDoesNotMoveProgress() {
        val follower = RouteFollower(route(0.0 to 0.0, 1000.0 to 0.0))
        follower.go(200.0)
        assertEquals(200.0, follower.go(700.0, 200.0).alongMeters, 2.0)
    }

    @Test
    fun turningBackIsTheWrongWayUntilHeadingOnAgain() {
        val follower = RouteFollower(route(0.0 to 0.0, 1000.0 to 0.0))
        for (east in 0..600 step 20) follower.go(east.toDouble())

        assertFalse(follower.go(570.0).wrongWay)
        assertTrue(follower.go(540.0).wrongWay)
        assertTrue(follower.go(500.0).wrongWay)

        assertTrue(follower.go(510.0).wrongWay)
        assertFalse(follower.go(525.0).wrongWay)
        assertFalse(follower.go(560.0).wrongWay)
    }

    @Test
    fun anOutAndBackRouteKeepsProgressingOnTheWayBack() {
        // East 500 m, then back along the same line, 2 m north.
        val follower = RouteFollower(route(0.0 to 0.0, 500.0 to 0.0, 500.0 to 2.0, 0.0 to 2.0))
        assertEquals(1002.0, follower.totalMeters, 2.0)

        for (east in 0..500 step 10) follower.go(east.toDouble())
        var status = follower.go(500.0)
        for (east in 490 downTo 0 step 10) status = follower.go(east.toDouble(), 1.0)

        assertFalse(status.wrongWay)
        assertTrue(status.alongMeters > 950.0, "along ${status.alongMeters}")
        assertTrue(status.arrived)
    }

    @Test
    fun aLoopStartsAtTheStartNotTheEnd() {
        val follower = RouteFollower(route(0.0 to 0.0, 300.0 to 0.0, 300.0 to 300.0, 0.0 to 300.0, 0.0 to 0.0))
        val status = follower.go(0.0)
        assertEquals(0.0, status.alongMeters, 2.0)
        assertFalse(status.arrived)
    }

    @Test
    fun startingAwayFromTheRouteWarnsOfNothingUntilItIsReached() {
        val follower = RouteFollower(route(0.0 to 0.0, 1000.0 to 0.0))
        repeat(5) {
            val status = follower.go(0.0, 300.0 - it * 20)
            assertFalse(status.offRoute)
            assertNotNull(status.approachMeters)
        }
        assertEquals(220.0, assertNotNull(follower.go(0.0, 220.0).approachMeters), 2.0)

        val joined = follower.go(10.0, 5.0)
        assertNull(joined.approachMeters)
        assertFalse(joined.offRoute)

        follower.go(20.0, 100.0)
        follower.go(30.0, 100.0)
        assertTrue(follower.go(40.0, 100.0).offRoute)
    }

    @Test
    fun climbAndTimeLeftFollowProgress() {
        // 1 km east climbing 100 m, then 1 km back east descending 50 m.
        val points = TrackPoints.of(
            listOf(
                at(0.0).copy(elevation = 1000.0),
                at(1000.0).copy(elevation = 1100.0),
                at(2000.0).copy(elevation = 1050.0),
            ),
        )
        val follower = RouteFollower(points)

        val start = follower.go(0.0)
        assertEquals(100.0, assertNotNull(start.remainingAscentMeters), 0.5)
        assertEquals(50.0, assertNotNull(start.remainingDescentMeters), 0.5)
        // Flat 0.5 h, climb 0.25 + 0.083 h: 0.5 + 0.333 / 2 = 0.667 h.
        assertEquals(2_400.0, start.estimatedRemainingSeconds, 15.0)

        val halfwayUp = follower.go(500.0)
        assertEquals(50.0, assertNotNull(halfwayUp.remainingAscentMeters), 1.0)

        val top = follower.go(1000.0)
        assertEquals(0.0, assertNotNull(top.remainingAscentMeters), 0.5)
        assertEquals(50.0, assertNotNull(top.remainingDescentMeters), 0.5)
    }

    @Test
    fun noElevationsMeansNoClimbLeft() {
        val status = RouteFollower(route(0.0 to 0.0, 1000.0 to 0.0)).go(0.0)
        assertNull(status.remainingAscentMeters)
        assertEquals(900.0, status.estimatedRemainingSeconds, 5.0)
    }

    @Test
    fun aReversedRouteRunsBackToTheStart() {
        val points = route(0.0 to 0.0, 500.0 to 0.0, 1000.0 to 0.0)
        val reversed = points.reversedRoute()
        assertEquals(points.latitude(2), reversed.latitude(0))
        assertEquals(points.longitude(0), reversed.longitude(2))

        val follower = RouteFollower(reversed)
        for (east in 1000 downTo 600 step 20) follower.go(east.toDouble())
        val status = follower.go(600.0)
        assertEquals(400.0, status.alongMeters, 2.0)
        assertFalse(status.wrongWay)
    }

    @Test
    fun anEmptyRouteNeverFails() {
        val status = RouteFollower(TrackPoints.EMPTY).update(40.0, -4.0)
        assertEquals(0.0, status.totalMeters)
    }
}
