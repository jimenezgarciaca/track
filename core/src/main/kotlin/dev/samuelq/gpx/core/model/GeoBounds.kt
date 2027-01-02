package dev.samuelq.gpx.core.model

/** A latitude/longitude box, in degrees. Never crosses the antimeridian: tracks that do get the long way round. */
public data class GeoBounds(
    val southLatitude: Double,
    val westLongitude: Double,
    val northLatitude: Double,
    val eastLongitude: Double,
)

/** Null for no points. */
public fun TrackPoints.bounds(): GeoBounds? {
    if (size == 0) return null
    var south = Double.POSITIVE_INFINITY
    var west = Double.POSITIVE_INFINITY
    var north = Double.NEGATIVE_INFINITY
    var east = Double.NEGATIVE_INFINITY
    for (i in indices) {
        val latitude = latitude(i)
        val longitude = longitude(i)
        if (latitude < south) south = latitude
        if (latitude > north) north = latitude
        if (longitude < west) west = longitude
        if (longitude > east) east = longitude
    }
    return GeoBounds(south, west, north, east)
}

/**
 * Whether this and [area] share any ground. [area]'s longitudes may run past ±180, as a view
 * across the antimeridian's do, so it's tried a world either side too.
 */
public fun GeoBounds.overlaps(area: GeoBounds): Boolean {
    if (southLatitude > area.northLatitude || northLatitude < area.southLatitude) return false
    if (area.eastLongitude - area.westLongitude >= 360.0) return true
    return (-1..1).any { world ->
        val shift = world * 360.0
        westLongitude + shift <= area.eastLongitude && eastLongitude + shift >= area.westLongitude
    }
}

/**
 * Whether the line these points draw touches [area], even between two points that are both outside.
 * [area]'s longitudes may run past ±180, as a view of the map's do.
 */
public fun TrackPoints.passesThrough(area: GeoBounds): Boolean {
    for (segment in 0 until segmentCount) {
        val start = segmentStart(segment)
        for (i in start until segmentEnd(segment)) {
            val from = if (i > start) i - 1 else i
            for (shift in WORLD_SHIFTS) {
                if (area.meetsLine(longitude(from) + shift, latitude(from), longitude(i) + shift, latitude(i))) return true
            }
        }
    }
    return false
}

private val WORLD_SHIFTS = doubleArrayOf(0.0, -360.0, 360.0)

/** Clips the line to the box one side at a time (Liang-Barsky); something left is a touch. */
private fun GeoBounds.meetsLine(x0: Double, y0: Double, x1: Double, y1: Double): Boolean {
    var enter = 0.0
    var leave = 1.0

    /** False once nothing is left: [step] is how fast the line nears a side that is [room] away. */
    fun clip(step: Double, room: Double): Boolean {
        if (step == 0.0) return room >= 0.0
        val at = room / step
        if (step < 0.0) enter = maxOf(enter, at) else leave = minOf(leave, at)
        return enter <= leave
    }
    return clip(x0 - x1, x0 - westLongitude) &&
        clip(x1 - x0, eastLongitude - x0) &&
        clip(y0 - y1, y0 - southLatitude) &&
        clip(y1 - y0, northLatitude - y0)
}
