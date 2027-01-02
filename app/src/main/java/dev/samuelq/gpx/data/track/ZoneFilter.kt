package dev.samuelq.gpx.data.track

import dev.samuelq.gpx.core.model.GeoBounds
import dev.samuelq.gpx.core.model.overlaps
import dev.samuelq.gpx.data.db.TrackEntity
import dev.samuelq.gpx.data.db.TrackSummary

/**
 * Tells which tracks pass through an area: by their box first, and by their points only if that
 * leaves a doubt, as a big loop's box holds much it never nears. Answers for the last area are
 * kept, so a change to a row doesn't reread files. For one caller at a time.
 */
class ZoneFilter(private val repository: TrackRepository) {
    private var last: GeoBounds? = null
    private val known = HashMap<Long, Pair<TrackSummary, Boolean>>()

    suspend fun holds(track: TrackEntity, area: GeoBounds): Boolean {
        if (area != last) {
            known.clear()
            last = area
        }
        if (!track.bounds.overlaps(area)) return false
        known[track.id]?.let { (summary, held) -> if (summary == track.summary) return held }
        return repository.passesThrough(track, area).also { known[track.id] = track.summary to it }
    }
}
