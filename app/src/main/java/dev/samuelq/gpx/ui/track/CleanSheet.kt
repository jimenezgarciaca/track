package dev.samuelq.gpx.ui.track

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.samuelq.gpx.R
import dev.samuelq.gpx.core.analysis.Detour
import dev.samuelq.gpx.core.analysis.TrackProfile
import dev.samuelq.gpx.core.analysis.without
import dev.samuelq.gpx.core.model.TrackPoint
import dev.samuelq.gpx.core.model.TrackPoints
import dev.samuelq.gpx.ui.EdgePadding
import dev.samuelq.gpx.ui.format.LocalFormatters
import dev.samuelq.gpx.ui.format.tabularFigures
import java.time.Instant

/** A track's [detours], and which of them to drop: all, until told otherwise. */
@Immutable
class Cleaning(
    val trackId: Long,
    private val profile: TrackProfile,
    val detours: List<Detour>,
    val dropped: List<Detour> = detours,
) {
    val points: TrackPoints get() = profile.points

    /** The track without them. */
    val left: TrackPoints = points.without(dropped)

    val metersBefore: Double get() = profile.stats.distanceMeters
    val metersAfter: Double get() = metersBefore - dropped.sumOf(::metersOf)

    fun metersOf(detour: Detour): Double =
        (profile.distanceMeters[detour.to] - profile.distanceMeters[detour.from]).toDouble()

    /** How far along the track it starts. */
    fun metersTo(detour: Detour): Double = profile.distanceMeters[detour.from].toDouble()

    fun startOf(detour: Detour): Instant? =
        if (profile.hasTime) Instant.ofEpochMilli(points.timeMillis(detour.from)) else null

    /** In track order either way. */
    fun toggled(detour: Detour) =
        Cleaning(trackId, profile, detours, detours.filter { (it in dropped) != (it == detour) })
}

/** Chooses which detours to drop, as the map shows them. All of it is in the peek, so the map stays in view. */
@Composable
fun CleanSheet(
    cleaning: Cleaning,
    title: String,
    /** As the map draws what's dropped. */
    droppedColor: Color,
    onToggle: (Detour) -> Unit,
    onShow: (TrackPoint) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onPeekHeightChange: (Dp) -> Unit,
) {
    val density = LocalDensity.current
    val formatters = LocalFormatters.current
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.onSizeChanged { onPeekHeightChange(with(density) { it.height.toDp() }) }) {
            Text(
                text = stringResource(R.string.clean_title, title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = EdgePadding).semantics { heading() },
            )
            Text(
                text = stringResource(
                    R.string.clean_distance,
                    formatters.distance(cleaning.metersBefore),
                    formatters.distance(cleaning.metersAfter),
                ),
                style = MaterialTheme.typography.titleMedium.tabularFigures(),
                modifier = Modifier.padding(horizontal = EdgePadding, vertical = 4.dp),
            )
            Text(
                text = stringResource(R.string.clean_explanation),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = EdgePadding),
            )
            Column(Modifier.padding(vertical = 4.dp).heightIn(max = ListMaxHeight).verticalScroll(rememberScrollState())) {
                cleaning.detours.forEach { detour ->
                    DetourRow(
                        text = stringResource(
                            R.string.clean_detour,
                            cleaning.startOf(detour)?.let { formatters.time(it) }
                                ?: formatters.distance(cleaning.metersTo(detour)),
                            formatters.distance(cleaning.metersOf(detour)),
                        ),
                        dropped = detour in cleaning.dropped,
                        color = droppedColor,
                        onToggle = { onToggle(detour) },
                        onShow = { onShow(cleaning.points[(detour.from + detour.to) / 2]) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = EdgePadding).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
                Button(onClick = onSave, enabled = cleaning.dropped.isNotEmpty()) {
                    Text(stringResource(R.string.clean_save))
                }
            }
        }
        // Past the peek, which the sheet needs something taller than to anchor to.
        Spacer(Modifier.navigationBarsPadding().height(16.dp))
    }
}

/** The row toggles; its button finds the detour on the map. */
@Composable
private fun DetourRow(text: String, dropped: Boolean, color: Color, onToggle: () -> Unit, onShow: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = dropped, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(start = EdgePadding, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = dropped, onCheckedChange = null)
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge.tabularFigures(), modifier = Modifier.weight(1f))
        if (dropped) Box(Modifier.size(width = 20.dp, height = 3.dp).clip(CircleShape).background(color))
        IconButton(onClick = onShow) {
            Icon(painterResource(R.drawable.ic_fit), stringResource(R.string.settings_maps_show))
        }
    }
}

/** A few rows; the rest scroll, so the map keeps its room. */
private val ListMaxHeight = 168.dp
