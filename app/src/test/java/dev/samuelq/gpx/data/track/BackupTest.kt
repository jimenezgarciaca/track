package dev.samuelq.gpx.data.track

import dev.samuelq.gpx.core.model.TrackPoint
import dev.samuelq.gpx.core.model.TrackPoints
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class BackupTest {

    /** [contents] says which track each file really holds. */
    private suspend fun missing(names: Map<Long, String>, vararg contents: Pair<String, Long?>): Set<Long> =
        missingFrom(contents.map { it.first }, names) { id, file -> contents[file].second == id }

    @Test
    fun `an empty folder lacks them all`() = runTest {
        assertEquals(setOf(1L, 2L), missing(mapOf(1L to "a.gpx", 2L to "b.gpx")))
    }

    @Test
    fun `another track's file of the same name doesn't count`() = runTest {
        val names = mapOf(1L to "Paseo.gpx", 2L to "Paseo.gpx")
        assertEquals(setOf(2L), missing(names, "Paseo.gpx" to 1L))
        assertEquals(setOf(1L), missing(names, "Paseo.gpx" to 2L))
    }

    @Test
    fun `numbered copies are found, so nothing is copied twice`() = runTest {
        val names = mapOf(1L to "Paseo.gpx", 2L to "Paseo.gpx")
        assertEquals(emptySet(), missing(names, "paseo (2).gpx" to 1L, "Paseo.gpx" to 2L))
    }

    @Test
    fun `a broken or unrelated file doesn't count`() = runTest {
        assertEquals(setOf(1L), missing(mapOf(1L to "Paseo.gpx"), "Paseo.gpx" to null, "Paseo largo.gpx" to 1L))
    }

    @Test
    fun `a name cut short on its way out is still found`() = runTest {
        val long = "x".repeat(400)
        val file = dev.samuelq.gpx.data.uniqueName("$long.gpx", "gpx", "track") { false }
        assertEquals(emptySet(), missing(mapOf(1L to "$long.gpx"), file to 1L))
    }

    @Test
    fun `two identical tracks need two files`() = runTest {
        val names = mapOf(1L to "a.gpx", 2L to "a.gpx")
        assertEquals(setOf(2L), missingFrom(listOf("a.gpx"), names) { _, _ -> true })
        assertEquals(emptySet(), missingFrom(listOf("a.gpx", "a (2).gpx"), names) { _, _ -> true })
    }

    @Test
    fun `points are compared by place and time alone`() {
        val at = Instant.parse("2026-01-01T09:00:00Z")
        val points = List(3) { TrackPoint(1.0 + it, 2.0, 100.0, at.plusSeconds(it.toLong())) }
        val track = TrackPoints.of(points)
        assertTrue(track.samePlacesAndTimes(TrackPoints.of(points.map { it.copy(elevation = null) })))
        assertFalse(track.samePlacesAndTimes(TrackPoints.of(points.dropLast(1))))
        assertFalse(track.samePlacesAndTimes(TrackPoints.of(points.map { it.copy(longitude = 3.0) })))
        assertFalse(track.samePlacesAndTimes(TrackPoints.of(points.map { it.copy(time = at) })))
    }
}
