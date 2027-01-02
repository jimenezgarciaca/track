package dev.samuelq.gpx.core.analysis

import dev.samuelq.gpx.core.model.TrackPoints
import dev.samuelq.gpx.core.model.TrackPointsBuilder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot

/** A stretch walked back and forth: without the points strictly between, [from] and [to] join a few metres apart. */
public data class Detour(val from: Int, val to: Int)

/** Finds where a track goes back over its own steps and then carries on, as when walking a dog. */
public object DetourFinder {

    /** How near its start a detour has to end. */
    private const val JOIN_METERS = 6.0

    /** Shorter than this is GPS noise. */
    private const val MIN_METERS = 12.0

    /** Longer than this is taken as part of the route. */
    private const val MAX_METERS = 600.0

    /** At the track's ends, where there's too little route to judge by, only this much. */
    private const val MAX_METERS_AT_ENDS = 100.0

    /** The way back is this near the way out. */
    private const val RETRACE_METERS = 10.0

    /** Points nearer than this along the track are neighbours, not a second pass. */
    private const val PASS_METERS = 30.0

    /** What needn't be walked twice: a share for noise, and the turn itself. */
    private const val FREE_SHARE = 0.2
    private const val FREE_METERS = 30.0

    /** How far either side of a detour the route is compared, and how far apart it must be by then. */
    private const val BEYOND_METERS = 30.0

    /** Same place, other height: a tight zigzag or a bridge. */
    private const val LEVEL_METERS = 10.0

    /** Points nearer the last than this are the same place. */
    private const val STILL_METERS = 0.5

    private const val METERS_PER_DEGREE = 111_195.0

    /** In order and not overlapping, though one may start where the last ended. */
    public fun find(points: TrackPoints): List<Detour> {
        val path = Path(points)
        val found = ArrayList<Detour>()
        var from = 0
        while (from < path.size - 2) {
            val to = path.closing(from)
            if (to > from) {
                found += Detour(path.at[from], path.at[to])
                from = to
            } else {
                from++
            }
        }
        return found
    }

    /** The places a track passes through, on a plane in metres, without its standstills. */
    private class Path(points: TrackPoints) {
        /** Each place's index in the track. */
        val at: IntArray
        val size: Int get() = at.size

        private val x: DoubleArray
        private val y: DoubleArray
        private val elevation: FloatArray

        /** Metres walked up to each place. */
        private val walked: DoubleArray

        /** The latest earlier and the earliest later pass by each place, or -1 and [size]. */
        private val before: IntArray
        private val after: IntArray

        init {
            val scale = if (points.size == 0) 0.0 else cos(Math.toRadians(points.latitude(0))) * METERS_PER_DEGREE
            val allX = DoubleArray(points.size) { (points.longitude(it) - points.longitude(0)) * scale }
            val allY = DoubleArray(points.size) { (points.latitude(it) - points.latitude(0)) * METERS_PER_DEGREE }
            val kept = IntArray(points.size)
            var count = 0
            for (i in points.indices) {
                val last = if (count > 0) kept[count - 1] else -1
                if (last < 0 || hypot(allX[i] - allX[last], allY[i] - allY[last]) >= STILL_METERS) kept[count++] = i
            }
            at = kept.copyOf(count)
            x = DoubleArray(count) { allX[at[it]] }
            y = DoubleArray(count) { allY[at[it]] }
            elevation = FloatArray(count) { points.elevation(at[it]) }
            walked = DoubleArray(count)
            for (i in 1 until count) walked[i] = walked[i - 1] + apart(i - 1, i)
            before = IntArray(count) { i -> pass(i, -1) ?: -1 }
            after = IntArray(count) { i -> pass(i, 1) ?: count }
        }

        private fun apart(i: Int, j: Int) = hypot(x[i] - x[j], y[i] - y[j])

        private fun pass(i: Int, step: Int): Int? {
            var j = i + step
            while (j in walked.indices) {
                val along = abs(walked[i] - walked[j])
                if (along > MAX_METERS) return null
                if (along > PASS_METERS && apart(i, j) < RETRACE_METERS) return j
                j += step
            }
            return null
        }

        /** Where the longest detour from [from] ends, or -1. */
        fun closing(from: Int): Int {
            var to = from
            while (to < size - 1 && walked[to + 1] - walked[from] <= MAX_METERS) to++
            while (to > from + 1 && walked[to] - walked[from] >= MIN_METERS) {
                if (isDetour(from, to)) return to
                to--
            }
            return -1
        }

        private fun isDetour(from: Int, to: Int): Boolean {
            val gap = apart(from, to)
            val length = walked[to] - walked[from]
            return gap <= JOIN_METERS &&
                // Else a sharp bend.
                length >= 3 * gap &&
                length <= walked[size - 1] / 2 &&
                // NaN, for no elevation, compares false.
                !(abs(elevation[from] - elevation[to]) > LEVEL_METERS) &&
                carriesOn(from, to, length) &&
                isRetraced(from, to, length)
        }

        /** Whether the route goes on elsewhere, rather than back the way it came as at a turning point. */
        private fun carriesOn(from: Int, to: Int, length: Double): Boolean {
            var i = from
            while (i > 0 && walked[from] - walked[i] < BEYOND_METERS) i--
            var j = to
            while (j < size - 1 && walked[j] - walked[to] < BEYOND_METERS) j++
            val atAnEnd = walked[from] - walked[i] < BEYOND_METERS || walked[j] - walked[to] < BEYOND_METERS
            return if (atAnEnd) length <= MAX_METERS_AT_ENDS else apart(i, j) >= BEYOND_METERS
        }

        /** Whether it was walked at least twice, as a loop round a pond isn't. */
        private fun isRetraced(from: Int, to: Int, length: Double): Boolean {
            var once = 0.0
            for (i in from + 1..to) {
                if (before[i] < from && after[i] > to) once += walked[i] - walked[i - 1]
            }
            return once <= FREE_SHARE * length + FREE_METERS
        }
    }
}

/** These points less what's strictly inside each of [detours], times untouched, still cut where segments begin. */
public fun TrackPoints.without(detours: Collection<Detour>): TrackPoints {
    val dropped = BooleanArray(size)
    for (detour in detours) dropped.fill(true, detour.from + 1, detour.to)
    val out = TrackPointsBuilder(capacity = maxOf(1, size))
    var segment = 0
    for (i in indices) {
        while (segment < segmentCount && segmentStart(segment) <= i) {
            out.startSegment()
            segment++
        }
        if (!dropped[i]) out.add(latitude(i), longitude(i), elevation(i), timeMillis(i), accuracy(i))
    }
    return out.build()
}
