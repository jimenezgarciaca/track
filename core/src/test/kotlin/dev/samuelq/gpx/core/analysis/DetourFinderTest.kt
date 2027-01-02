package dev.samuelq.gpx.core.analysis

import dev.samuelq.gpx.core.model.TrackPoint
import dev.samuelq.gpx.core.model.TrackPoints
import java.time.Instant
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** All routes here are made up, in metres from a point on the equator. */
class DetourFinderTest {

    private val start = Instant.parse("2026-01-01T09:00:00Z")

    /** A point every 5 m along [corners], each x, y and optionally elevation. */
    private fun walk(vararg corners: DoubleArray): List<TrackPoint> {
        val places = ArrayList<DoubleArray>()
        corners.toList().zipWithNext { a, b ->
            val steps = maxOf(1, (hypot(b[0] - a[0], b[1] - a[1]) / 5).toInt())
            for (i in 0 until steps) {
                places += DoubleArray(3) { k -> a[k] + (b[k] - a[k]) * i / steps }
            }
        }
        places += corners.last()
        return places.mapIndexed { i, (x, y, z) ->
            TrackPoint(y / DEGREE, x / DEGREE, z, start.plusSeconds(4L * i))
        }
    }

    private fun at(x: Number, y: Number = 0, z: Number = 0) = doubleArrayOf(x.toDouble(), y.toDouble(), z.toDouble())

    private fun circle(x: Double, y: Double, radius: Double) = Array(37) {
        val a = Math.toRadians(it * 10.0)
        at(x + radius * sin(a), y + radius - radius * cos(a))
    }

    private fun lengthOf(points: TrackPoints) = TrackAnalyzer.analyze(points, Double.MAX_VALUE).stats.distanceMeters

    /** What's left of [corners] once cleaned, in metres. */
    private fun cleaned(vararg corners: DoubleArray): Double {
        val points = TrackPoints.of(walk(*corners))
        return lengthOf(points.without(DetourFinder.find(points)))
    }

    private fun assertKeptWhole(vararg corners: DoubleArray) =
        assertEquals(emptyList(), DetourFinder.find(TrackPoints.of(walk(*corners))))

    @Test
    fun `a step back is dropped`() {
        assertEquals(1500.0, cleaned(at(0), at(500), at(420), at(1500)), 15.0)
    }

    @Test
    fun `several passes over one stretch leave one`() {
        assertEquals(1500.0, cleaned(at(0), at(500), at(400), at(520), at(410), at(1500)), 30.0)
    }

    @Test
    fun `a spur and back is dropped`() {
        assertEquals(1500.0, cleaned(at(0), at(500), at(500, 120), at(500), at(1500)), 15.0)
    }

    @Test
    fun `wandering about at the end is dropped`() {
        assertEquals(1000.0, cleaned(at(0), at(1000), at(1000, 10), at(1005), at(1000)), 10.0)
    }

    @Test
    fun `an out and back is kept whole`() {
        assertKeptWhole(at(0), at(2000), at(0, 3))
        assertKeptWhole(at(0), at(300), at(0, 2))
    }

    @Test
    fun `a loop with a shared way out and back is kept whole`() {
        assertKeptWhole(at(0), at(900), *circle(900.0, 0.0, 60.0), at(0, 2))
    }

    @Test
    fun `zigzags and a turn round a pond are kept`() {
        assertKeptWhole(at(0), at(200), at(0, 40), at(200, 80), at(0, 120), at(200, 160))
        assertKeptWhole(at(0), at(500), *circle(500.0, 0.0, 25.0), at(1200))
    }

    @Test
    fun `a tight zigzag uphill is kept`() {
        assertKeptWhole(at(0), at(500), at(600, 0, 15), at(500, 5, 30), at(-500, 5, 30))
    }

    @Test
    fun `a longer spur is part of the route`() {
        assertKeptWhole(at(0), at(1000), at(1000, 400), at(1000), at(3000))
    }

    @Test
    fun `tracks too short for one have none`() {
        assertEquals(emptyList(), DetourFinder.find(TrackPoints.EMPTY))
        assertKeptWhole(at(0), at(5))
    }

    @Test
    fun `standing still is not a detour and stays`() {
        val walk = walk(at(0), at(200))
        val still = List(50) { walk.last().copy(time = walk.last().time!!.plusSeconds(10L * (it + 1))) }
        assertEquals(emptyList(), DetourFinder.find(TrackPoints.of(walk + still)))
    }

    @Test
    fun `without drops only what is strictly inside and keeps times`() {
        val points = TrackPoints.of(walk(at(0), at(50)))
        val kept = points.without(listOf(Detour(2, 5), Detour(5, 7)))
        assertEquals(listOf(0, 1, 2, 5, 7, 8, 9, 10).map { points.timeMillis(it) }, kept.indices.map(kept::timeMillis))
    }

    @Test
    fun `without keeps segments apart even when one starts inside`() {
        val walk = walk(at(0), at(50))
        val points = TrackPoints.of(walk.subList(0, 4), walk.subList(4, 11))
        val kept = points.without(listOf(Detour(2, 6)))
        assertEquals(2, kept.segmentCount)
        assertEquals(3, kept.segmentStart(1))
        assertTrue(points.without(emptyList()).size == points.size)
    }

    private companion object {
        const val DEGREE = 111_195.0
    }
}
