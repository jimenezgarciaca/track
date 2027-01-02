package dev.samuelq.gpx.core.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PassesThroughTest {

    private val area = GeoBounds(southLatitude = 0.0, westLongitude = 0.0, northLatitude = 1.0, eastLongitude = 1.0)

    /** One segment through [places], each longitude to latitude. */
    private fun line(vararg places: Pair<Double, Double>) = places.map { (x, y) -> TrackPoint(latitude = y, longitude = x) }

    private fun passes(vararg places: Pair<Double, Double>) = TrackPoints.of(line(*places)).passesThrough(area)

    @Test
    fun `a point inside is enough`() {
        assertTrue(passes(0.5 to 0.5))
        assertTrue(passes(5.0 to 5.0, 0.5 to 0.5))
    }

    @Test
    fun `a line crossing between points outside counts`() {
        assertTrue(passes(-1.0 to 0.5, 2.0 to 0.5))
        assertTrue(passes(0.5 to 2.0, 0.5 to -1.0))
        assertTrue(passes(-0.2 to 0.5, 0.5 to 1.2))
    }

    @Test
    fun `a loop round the area whose box holds it doesn't`() {
        assertFalse(passes(-1.0 to -1.0, 2.0 to -1.0, 2.0 to 2.0, -1.0 to 2.0, -1.0 to -1.0))
    }

    @Test
    fun `a line past a corner doesn't`() {
        assertFalse(passes(-1.0 to 0.5, 0.5 to 2.0))
    }

    @Test
    fun `a gap between segments isn't a line`() {
        assertFalse(TrackPoints.of(line(-2.0 to 0.5, -1.0 to 0.5), line(2.0 to 0.5, 3.0 to 0.5)).passesThrough(area))
    }

    @Test
    fun `a view past the antimeridian finds what's on its other side`() {
        val view = GeoBounds(0.0, 179.0, 1.0, 181.0)
        assertTrue(TrackPoints.of(line(-179.5 to 0.5)).passesThrough(view))
        assertFalse(TrackPoints.of(line(-178.5 to 0.5)).passesThrough(view))
    }

    @Test
    fun `no points, no pass`() {
        assertFalse(TrackPoints.EMPTY.passesThrough(area))
    }
}
