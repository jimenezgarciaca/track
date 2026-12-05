package dev.samuelq.gpx.ui.record

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.samuelq.gpx.R
import dev.samuelq.gpx.core.analysis.FollowStatus
import dev.samuelq.gpx.core.analysis.TrackProfile
import dev.samuelq.gpx.data.record.RecordingState
import dev.samuelq.gpx.data.record.RecordingStatus
import dev.samuelq.gpx.ui.DialogTitle
import dev.samuelq.gpx.ui.EdgePadding
import dev.samuelq.gpx.ui.format.Formatters
import dev.samuelq.gpx.ui.format.LocalFormatters
import dev.samuelq.gpx.ui.format.spokenDuration
import dev.samuelq.gpx.ui.track.ProfileSheet
import dev.samuelq.gpx.ui.track.Stat
import dev.samuelq.gpx.ui.track.StatRow
import dev.samuelq.gpx.ui.track.distanceAndElapsed

/** The live recording in the sheet: status, numbers and controls in the peek, elevation below. */
@Composable
fun RecordingSheet(
    state: RecordingState.Active,
    /** Null until the recording has moved; the sheet shows an empty chart meanwhile. */
    profile: TrackProfile?,
    maxHeight: Dp,
    selectedIndex: Int?,
    onSelectedIndexChange: (Int?) -> Unit,
    onPeekHeightChange: (Dp) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
) {
    ProfileSheet(
        profile = profile,
        // One recording per sheet: a zoom survives the profile growing.
        viewKey = Unit,
        maxHeight = maxHeight,
        // The map's line can run ahead of a stale profile.
        selectedIndex = selectedIndex?.takeIf { it < (profile?.points?.size ?: 0) },
        onSelectedIndexChange = onSelectedIndexChange,
        onPeekHeightChange = onPeekHeightChange,
        pointCount = state.pointCount,
    ) {
        RecordingHeader(state, onPause, onResume, onStop)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordingHeader(
    state: RecordingState.Active,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
) {
    val formatters = LocalFormatters.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = EdgePadding, end = EdgePadding, top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Tells a cold start (settles soon) from being indoors (never will).
        val poorSignal = state.accuracyMeters?.takeIf { it > state.accuracyLimitMeters }

        val waiting = state.status == RecordingStatus.WAITING
        val status = when (state.status) {
            RecordingStatus.PAUSED -> stringResource(R.string.record_notification_paused)
            RecordingStatus.LOCATION_OFF -> stringResource(R.string.record_location_is_off)
            RecordingStatus.RECORDING -> stringResource(R.string.record_notification_active)
            RecordingStatus.WAITING ->
                poorSignal
                    ?.let { stringResource(R.string.record_weak_signal, formatters.meters(it)) }
                    ?: stringResource(R.string.record_waiting_for_fix)
        }
        // Announced on change, so without the accuracy, which changes with every fix.
        val spokenStatus = if (poorSignal != null && waiting) {
            stringResource(R.string.record_weak_signal_spoken)
        } else {
            status
        }
        val simulated = stringResource(R.string.follow_simulated).takeIf { state.simulated }

        Text(
            text = listOfNotNull(status, simulated).joinToString(Formatters.SEPARATOR),
            modifier = Modifier.semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = listOfNotNull(spokenStatus, simulated).joinToString(", ")
            },
            style = MaterialTheme.typography.titleMedium,
            color = if ((poorSignal != null && waiting) || state.status == RecordingStatus.LOCATION_OFF) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )

        if (state.followId != null) FollowLine(state.follow, state.followReversed)

        val speedLabel = stringResource(R.string.chart_speed)
        StatRow(
            distanceAndElapsed(state.distanceMeters, state.totalSeconds) + Stat(
                speedLabel,
                // Blank, not zero, until the first fix.
                state.currentSpeedMps?.let(formatters::speed) ?: Formatters.EMPTY,
            ),
        )

        // Wraps, not clips, at large font scales.
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Icon only, so flipping between the two can't change its width.
            FilledTonalIconButton(onClick = if (state.paused) onResume else onPause) {
                Icon(
                    painterResource(if (state.paused) R.drawable.ic_play_arrow else R.drawable.ic_pause),
                    contentDescription = stringResource(
                        if (state.paused) R.string.record_resume else R.string.record_pause,
                    ),
                )
            }

            Button(onClick = onStop) { Text(stringResource(R.string.record_stop)) }
        }
    }
}

/** What's left of the followed track, and any warning, which is announced as it comes. */
@Composable
private fun FollowLine(follow: FollowStatus?, reversed: Boolean) {
    val formatters = LocalFormatters.current
    val remaining = follow?.let { stringResource(R.string.follow_remaining, formatters.distance(it.remainingMeters)) }
        ?: stringResource(R.string.follow_waiting)
    val climb = follow?.let { f ->
        f.remainingAscentMeters?.let { up ->
            stringResource(R.string.follow_climb, formatters.meters(up), formatters.meters(f.remainingDescentMeters ?: 0.0))
        }
    }
    val time = follow?.let { stringResource(R.string.follow_time, hoursAndMinutes(it.estimatedRemainingSeconds)) }
    val details = listOfNotNull(
        climb,
        time,
        stringResource(R.string.follow_reversed).takeIf { reversed },
    ).joinToString(Formatters.SEPARATOR)
    val warning = when {
        follow == null -> null
        follow.approachMeters != null -> stringResource(
            R.string.follow_approach,
            formatters.meters(follow.approachMeters ?: 0.0),
        )
        follow.offRoute -> stringResource(
            R.string.follow_off_route,
            formatters.meters(follow.offRouteMeters ?: 0.0),
        )
        follow.wrongWay -> stringResource(R.string.follow_wrong_way_alert)
        follow.arrived -> stringResource(R.string.follow_arrived)
        else -> null
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = remaining,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
        )
    }
    if (details.isNotEmpty()) {
        Text(
            text = details,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    warning?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.titleMedium,
            color = if (follow != null && !follow.offRoute && !follow.wrongWay) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.error
            },
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        )
    }
}

/** "1 h 35 min", or "35 min" under an hour, rounded to five minutes: it's an estimate. */
private fun hoursAndMinutes(seconds: Double): String {
    val minutes = (Math.round(seconds / 300.0) * 5).toInt().coerceAtLeast(5)
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> "$m min"
        m == 0 -> "$h h"
        else -> "$h h $m min"
    }
}
