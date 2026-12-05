package dev.samuelq.gpx.data.record

import dev.samuelq.gpx.core.analysis.haversineMeters
import dev.samuelq.gpx.core.model.TrackPoint
import dev.samuelq.gpx.core.model.TrackPoints
import java.time.Instant
import kotlin.math.cos
import kotlin.math.hypot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Fixes along [route] at [SPEED_MPS], one a second, to try following without walking it. On the
 * way it leaves the route for a while, and later turns back for a stretch, so each alert fires.
 * At the end it keeps repeating the last position until the recording stops.
 */
internal fun simulatedFixes(route: TrackPoints): Flow<TrackPoint> = flow {
    if (route.size == 0) return@flow
    val cumulative = DoubleArray(route.size)
    for (i in 1 until route.size) {
        cumulative[i] = cumulative[i - 1] + haversineMeters(
            route.latitude(i - 1),
            route.longitude(i - 1),
            route.latitude(i),
            route.longitude(i),
        )
    }
    val total = cumulative.last()
    // Long enough on short routes for the full sideways distance.
    val detourStart = total * DETOUR_FROM
    val detour = detourStart..minOf(maxOf(total * DETOUR_TO, detourStart + DETOUR_MIN_METERS), total * TURN_AT / 2 + detourStart / 2)
    val turnAt = total * TURN_AT

    var along = 0.0
    var direction = 1
    var turnedBack = false
    var turnedFrom = 0.0
    while (true) {
        val offset = detourOffset(along, detour)
        emit(pointAt(route, cumulative, along, offset))
        if (along >= total) {
            delay(INTERVAL_MILLIS)
            continue
        }
        along = (along + direction * SPEED_MPS).coerceIn(0.0, total)
        when {
            direction == 1 && !turnedBack && along >= turnAt -> {
                direction = -1
                turnedBack = true
                turnedFrom = along
            }
            direction == -1 && along <= turnedFrom - TURN_BACK_METERS -> direction = 1
        }
        delay(INTERVAL_MILLIS)
    }
}

/** Sideways metres off the route: ramped in and out so no fix jumps implausibly far. */
private fun detourOffset(along: Double, detour: ClosedFloatingPointRange<Double>): Double {
    if (along !in detour) return 0.0
    val fromEdge = minOf(along - detour.start, detour.endInclusive - along)
    return DETOUR_METERS * (fromEdge / DETOUR_RAMP_METERS).coerceAtMost(1.0)
}

/** The route's point [along] metres in, moved [offset] metres to its left. */
private fun pointAt(route: TrackPoints, cumulative: DoubleArray, along: Double, offset: Double): TrackPoint {
    var i = cumulative.indexOfFirst { it >= along }.coerceAtLeast(1)
    if (route.size == 1) i = 0
    val a = (i - 1).coerceAtLeast(0)
    val length = cumulative[i] - cumulative[a]
    val t = if (length > 0) (along - cumulative[a]) / length else 0.0
    var latitude = route.latitude(a) + t * (route.latitude(i) - route.latitude(a))
    var longitude = route.longitude(a) + t * (route.longitude(i) - route.longitude(a))
    if (offset != 0.0 && length > 0) {
        val metersPerDegreeLon = METERS_PER_DEGREE * cos(Math.toRadians(latitude))
        val east = (route.longitude(i) - route.longitude(a)) * metersPerDegreeLon
        val north = (route.latitude(i) - route.latitude(a)) * METERS_PER_DEGREE
        val norm = hypot(east, north)
        // Left of the direction of travel: (-north, east).
        longitude += -north / norm * offset / metersPerDegreeLon
        latitude += east / norm * offset / METERS_PER_DEGREE
    }
    val elevationA = route.elevation(a)
    val elevationB = route.elevation(i)
    val elevation = if (elevationA.isNaN() || elevationB.isNaN()) null else elevationA + t * (elevationB - elevationA)
    return TrackPoint(
        latitude = latitude,
        longitude = longitude,
        elevation = elevation,
        time = Instant.now(),
        accuracyMeters = ACCURACY_METERS,
    )
}

/** About 36 km/h, so a route of several kilometres plays in minutes. */
private const val SPEED_MPS = 10.0
private const val INTERVAL_MILLIS = 1000L
private const val ACCURACY_METERS = 5.0

private const val DETOUR_FROM = 0.25
private const val DETOUR_TO = 0.32
private const val DETOUR_METERS = 80.0
private const val DETOUR_RAMP_METERS = 100.0
private const val DETOUR_MIN_METERS = 300.0

private const val TURN_AT = 0.6
private const val TURN_BACK_METERS = 120.0

private const val METERS_PER_DEGREE = 111_195.0
