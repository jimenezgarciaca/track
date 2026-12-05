package dev.samuelq.gpx.core.analysis

import dev.samuelq.gpx.core.model.TrackPoints
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

/** Where a position stands along a followed route. */
public data class FollowStatus(
    val totalMeters: Double,
    /** Progress along the route, by the route's own distance. */
    val alongMeters: Double,
    /** Distance to the route while off it; null while on it. */
    val offRouteMeters: Double?,
    /** On the route but heading back towards its start. */
    val wrongWay: Boolean,
    /** Within [RouteFollower.ARRIVED_METERS] of the end, on the route. */
    val arrived: Boolean,
    /** Distance to the route until it's first reached; null after. No warnings before then. */
    val approachMeters: Double? = null,
) {
    public val remainingMeters: Double get() = (totalMeters - alongMeters).coerceAtLeast(0.0)
    public val offRoute: Boolean get() = offRouteMeters != null
}

/**
 * Matches positions to a route: how far along it they are, and whether they have left it or
 * turned back. The route is one line through all its points, segment breaks included.
 *
 * Where the route passes the same place twice (an out-and-back, a loop's ends), the match
 * nearest ahead of the last one wins, so progress doesn't jump to the other pass. Leaving the
 * route takes [OFF_FIXES] fixes in a row past [OFF_METERS], and coming back is within
 * [BACK_METERS], so one stray fix neither raises nor clears it. Not thread-safe.
 */
public class RouteFollower(route: TrackPoints) {
    private val size = route.size
    private val latitudes = DoubleArray(size) { route.latitude(it) }
    private val longitudes = DoubleArray(size) { route.longitude(it) }

    /** Route distance at each point. */
    private val cumulative = DoubleArray(size).also {
        for (i in 1 until size) {
            it[i] = it[i - 1] + haversineMeters(latitudes[i - 1], longitudes[i - 1], latitudes[i], longitudes[i])
        }
    }

    public val totalMeters: Double = if (size > 0) cumulative[size - 1] else 0.0

    private var along: Double? = null
    private var furthest = 0.0
    private var wrongWay = false

    /** Lowest progress while going the wrong way. */
    private var lowest = 0.0
    private var offRoute = false
    private var farFixes = 0

    /** The route has been reached; until then, starting away from it isn't being off it. */
    private var joined = false

    public var status: FollowStatus? = null
        private set

    /** Matches a new position; returns the status, also kept in [status]. */
    public fun update(latitude: Double, longitude: Double): FollowStatus {
        if (size == 0) return FollowStatus(0.0, 0.0, null, wrongWay = false, arrived = false).also { status = it }
        val (nearest, near) = matches(latitude, longitude)

        // On or near the route: the match that best continues from the last.
        val match = if (near.isEmpty()) nearest else pick(near)

        if (!joined && match.distance <= BACK_METERS) joined = true
        if (match.distance > OFF_METERS) farFixes++ else farFixes = 0
        offRoute = joined && when {
            !offRoute && farFixes >= OFF_FIXES -> true
            offRoute && match.distance <= BACK_METERS -> false
            else -> offRoute
        }

        // Progress only moves while on the route, so a detour doesn't drag it along the nearest leg.
        if (!offRoute && match.distance <= OFF_METERS) {
            val progress = match.along
            along = progress
            if (wrongWay) {
                // Turned round again once progress grows from its lowest.
                lowest = minOf(lowest, progress)
                if (progress > lowest + TURNED_BACK_METERS) {
                    wrongWay = false
                    furthest = progress
                }
            } else if (progress < furthest - WRONG_WAY_METERS) {
                wrongWay = true
                lowest = progress
            } else {
                furthest = maxOf(furthest, progress)
            }
        }
        val progress = along ?: 0.0

        return FollowStatus(
            totalMeters = totalMeters,
            alongMeters = progress,
            offRouteMeters = match.distance.takeIf { offRoute },
            wrongWay = wrongWay && !offRoute,
            arrived = joined && !offRoute && totalMeters - progress <= ARRIVED_METERS,
            approachMeters = match.distance.takeIf { !joined },
        ).also { status = it }
    }

    /**
     * The step from the last match, tripled when backwards so a pass ahead wins, plus the
     * distance off the line, so a short link between two passes doesn't hold progress back.
     */
    private fun pick(near: List<Match>): Match {
        val last = along ?: return near.minBy { it.along }
        return near.minBy { m ->
            val step = m.along - last
            val stepCost = if (step >= -BACKSTEP_TOLERANCE_METERS) abs(step) else abs(step) * BACKWARD_PENALTY
            stepCost + m.distance * DISTANCE_WEIGHT
        }
    }

    private class Match(val along: Double, val distance: Double)

    /**
     * The nearest point on the route, and the closest point of each segment within
     * [OFF_METERS]. Only those are kept: this runs every fix over every segment.
     */
    private fun matches(latitude: Double, longitude: Double): Pair<Match, List<Match>> {
        if (size == 1) {
            val only = Match(0.0, haversineMeters(latitude, longitude, latitudes[0], longitudes[0]))
            return only to listOf(only).filter { it.distance <= OFF_METERS }
        }
        // Flat metres around the position: fine at the scale of a route segment.
        val metersPerDegreeLat = METERS_PER_DEGREE
        val metersPerDegreeLon = METERS_PER_DEGREE * cos(Math.toRadians(latitude))
        val near = ArrayList<Match>()
        var nearestAlong = 0.0
        var nearestDistance = Double.MAX_VALUE
        for (i in 0 until size - 1) {
            val ax = (longitudes[i] - longitude) * metersPerDegreeLon
            val ay = (latitudes[i] - latitude) * metersPerDegreeLat
            val bx = (longitudes[i + 1] - longitude) * metersPerDegreeLon
            val by = (latitudes[i + 1] - latitude) * metersPerDegreeLat
            val dx = bx - ax
            val dy = by - ay
            val lengthSquared = dx * dx + dy * dy
            // Projection of the position (the origin) onto the segment.
            val t = if (lengthSquared == 0.0) 0.0 else (-(ax * dx + ay * dy) / lengthSquared).coerceIn(0.0, 1.0)
            val px = ax + t * dx
            val py = ay + t * dy
            val distance = sqrt(px * px + py * py)
            val along = cumulative[i] + t * (cumulative[i + 1] - cumulative[i])
            if (distance < nearestDistance) {
                nearestDistance = distance
                nearestAlong = along
            }
            if (distance <= OFF_METERS) near += Match(along, distance)
        }
        return Match(nearestAlong, nearestDistance) to near
    }

    public companion object {
        /** Further than this from the route is off it, once [OFF_FIXES] fixes say so. */
        public const val OFF_METERS: Double = 40.0
        public const val OFF_FIXES: Int = 3

        /** Back on the route within this. */
        public const val BACK_METERS: Double = 25.0

        /** This far back from the furthest point reached is the wrong way. */
        public const val WRONG_WAY_METERS: Double = 50.0

        /** Going the right way again once progress grows this much from its lowest. */
        public const val TURNED_BACK_METERS: Double = 20.0

        public const val ARRIVED_METERS: Double = 30.0

        private const val BACKSTEP_TOLERANCE_METERS = 3.0
        private const val DISTANCE_WEIGHT = 2.0
        private const val BACKWARD_PENALTY = 3.0
        private const val METERS_PER_DEGREE = 111_195.0
    }
}
