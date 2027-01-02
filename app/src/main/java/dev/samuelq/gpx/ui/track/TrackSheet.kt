package dev.samuelq.gpx.ui.track

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.samuelq.gpx.R
import dev.samuelq.gpx.core.analysis.TrackProfile
import dev.samuelq.gpx.core.model.Waypoint
import dev.samuelq.gpx.data.track.LoadedTrack
import dev.samuelq.gpx.ui.EdgePadding
import dev.samuelq.gpx.ui.chart.BreakLabel
import dev.samuelq.gpx.ui.chart.ChartAxisGroup
import dev.samuelq.gpx.ui.chart.ChartSeries
import dev.samuelq.gpx.ui.chart.EmptyChart
import dev.samuelq.gpx.ui.chart.ProfileChart
import dev.samuelq.gpx.ui.chart.axisScale
import dev.samuelq.gpx.ui.chart.scrollView
import dev.samuelq.gpx.ui.chart.timeAxisScale
import dev.samuelq.gpx.ui.chart.yScale
import dev.samuelq.gpx.ui.chart.zoomView
import dev.samuelq.gpx.ui.format.Formatters
import dev.samuelq.gpx.ui.format.LocalFormatters
import dev.samuelq.gpx.ui.format.spokenDuration
import dev.samuelq.gpx.ui.format.tabularFigures
import dev.samuelq.gpx.ui.isLargeText
import dev.samuelq.gpx.ui.theme.LocalChartColors
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay

/** Peek height before a track loads, and the minimum after. */
val TrackSheetPeekHeight = 128.dp

/** Null until a new import's row arrives. */
@Immutable
class TrackActions(
    val onRename: () -> Unit,
    val onShare: () -> Unit,
    val onDelete: () -> Unit,
    /** Looks for detours to drop, and shows them. */
    val onClean: () -> Unit,
    /** Kept on the map when closed, so it can be compared with others. */
    val onMap: Boolean,
    val onToggleMap: () -> Unit,
    /** Starts a recording that follows this track. */
    val onFollow: () -> Unit,
    /** As [onFollow], from its end to its start. */
    val onFollowReverse: () -> Unit,
    /** As [onFollow], but replaying the track instead of reading the GPS, to try following out. */
    val onSimulate: () -> Unit,
)

/** Stats and elevation for the focused track; dragging the sheet is the only disclosure. */
@Composable
fun TrackSheet(
    loaded: LoadedTrack,
    title: String,
    /** The row's, like [title]; null before a new import's row arrives. */
    startedAtEpochMillis: Long?,
    routeColor: Color,
    maxHeight: Dp,
    selectedIndex: Int?,
    onSelectedIndexChange: (Int?) -> Unit,
    actions: TrackActions?,
    /** Measured height of the collapsed content, so the peek fits it. */
    onPeekHeightChange: (Dp) -> Unit,
    /** Close button, for the landscape panel. */
    onClose: (() -> Unit)? = null,
) {
    val profile = loaded.profile
    ProfileSheet(
        profile = profile,
        viewKey = profile,
        maxHeight = maxHeight,
        selectedIndex = selectedIndex,
        onSelectedIndexChange = onSelectedIndexChange,
        onPeekHeightChange = onPeekHeightChange,
        // The file's own <desc>; the app never writes one.
        description = loaded.track.description,
    ) {
        SheetTitle(
            name = title,
            routeColor = routeColor,
            actions = actions,
            onClose = onClose,
            modifier = Modifier.padding(start = EdgePadding, end = 4.dp),
        )

        StatRow(
            stats = trackHeadline(profile.stats, profile.hasTime, profile.hasElevation),
            modifier = Modifier.padding(start = EdgePadding, end = 8.dp),
        )

        startedAtEpochMillis?.let {
            Text(
                text = LocalFormatters.current.longDateTime(Instant.ofEpochMilli(it)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = EdgePadding).padding(top = 8.dp),
            )
        }

        actions?.let {
            Row(
                modifier = Modifier.padding(horizontal = EdgePadding, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FollowButton(
                    onFollow = it.onFollow,
                    onSimulate = it.onSimulate,
                    modifier = Modifier.weight(1f),
                )
                val reverse = stringResource(R.string.follow_reverse)
                FilledTonalIconButton(
                    onClick = it.onFollowReverse,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = reverse },
                ) {
                    Icon(painterResource(R.drawable.ic_swap), contentDescription = null)
                }
            }
        }
    }
}

/** Follow on a tap; a long press replays the track instead, to try following without walking it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FollowButton(onFollow: () -> Unit, onSimulate: () -> Unit, modifier: Modifier = Modifier) {
    val shape = ButtonDefaults.shape
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = modifier
            .clip(shape)
            .combinedClickable(
                onClickLabel = stringResource(R.string.follow_start),
                onLongClickLabel = stringResource(R.string.follow_simulate),
                onLongClick = onSimulate,
                onClick = onFollow,
            ),
    ) {
        Row(
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_play_arrow), contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.follow_start), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * [header] in the peek, then details and charts of [profile] below it; null shows empty
 * charts. A zoom lasts while [viewKey] does, and an unzoomed chart follows a growing profile.
 */
@Composable
fun ProfileSheet(
    profile: TrackProfile?,
    viewKey: Any,
    maxHeight: Dp,
    selectedIndex: Int?,
    onSelectedIndexChange: (Int?) -> Unit,
    onPeekHeightChange: (Dp) -> Unit,
    description: String? = null,
    /** Overrides the profile's, for a recording's count that moves with every fix. */
    pointCount: Int? = null,
    header: @Composable () -> Unit,
) {
    val density = LocalDensity.current

    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            // Taps not consumed by charts or buttons clear the selection.
            .pointerInput(Unit) {
                detectTapGestures { onSelectedIndexChange(null) }
            },
    ) {
        // Measured, since a larger font would push the date under the gesture bar.
        val measuredHeader = @Composable {
            Column(Modifier.onSizeChanged { onPeekHeightChange(with(density) { it.height.toDp() }) }) {
                header()
            }
        }
        // Scrolls with the rest at large text sizes, or a tall header could push controls out of a short panel.
        val scrollHeader = isLargeText()
        if (!scrollHeader) measuredHeader()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                // fill = false keeps a short sheet short.
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
        ) {
            if (scrollHeader) measuredHeader()
            // Just above the gesture bar at peek: a second hint, beside the handle, that there's more.
            HorizontalDivider(Modifier.padding(horizontal = EdgePadding, vertical = 8.dp))
            if (profile != null) {
                ProfileDetails(
                    profile = profile,
                    viewKey = viewKey,
                    selectedIndex = selectedIndex,
                    onSelectedIndexChange = onSelectedIndexChange,
                    description = description,
                    pointCount = pointCount,
                )
            } else {
                EmptyProfile(pointCount)
            }
        }
    }
}

@Composable
private fun ProfileDetails(
    profile: TrackProfile,
    viewKey: Any,
    selectedIndex: Int?,
    onSelectedIndexChange: (Int?) -> Unit,
    description: String?,
    pointCount: Int?,
) {
    val chartColors = LocalChartColors.current
    val formatters = LocalFormatters.current

    val xValues = profile.distanceMeters
    val xDomain = (xValues.firstOrNull() ?: 0f)..(xValues.lastOrNull() ?: 1f)
    // Null is the whole domain, which a live profile widens.
    var zoomed by remember(viewKey) { mutableStateOf<ClosedFloatingPointRange<Float>?>(null) }
    val xView = zoomed ?: xDomain
    // Reset per track and units, since the gutter only ever grows.
    val axisGroup = remember(viewKey, formatters) { ChartAxisGroup() }
    val onZoom: (Float, Float) -> Unit = remember(profile) {
        { anchor, zoom ->
            val view = zoomView(zoomed ?: xDomain, xDomain, anchor, zoom)
            zoomed = view.takeIf { it.endInclusive - it.start < xDomain.endInclusive - xDomain.start }
        }
    }
    val onScroll: (Float) -> Unit = remember(profile) {
        { by -> zoomed?.let { zoomed = scrollView(it, xDomain, by) } }
    }
    val xScale = remember(xView, formatters) {
        axisScale(xView.start, xView.endInclusive, perUnit = formatters.distancePerMeter)
    }
    // Keyed on the scale: label precision follows the step.
    val formatX: (Float) -> String = remember(formatters, xScale) { formatters.distanceAxisFor(xScale.step) }

    // Remembered: the chart keys its measured layout on these lambdas' identity.
    val elevationValue: (Float) -> String =
        remember(formatters) { { formatters.meters(it.toDouble()) } }
    val resources = LocalResources.current
    // Distance, then the time since the start.
    val positionValue: (Int) -> String = remember(formatters, profile, resources) {
        { i ->
            val distance = formatters.distance(profile.distanceMeters[i].toDouble())
            if (profile.hasTime) {
                val elapsed = Formatters.duration(profile.elapsedSeconds[i].toDouble())
                resources.getString(R.string.chart_position_elapsed, distance, elapsed)
            } else {
                distance
            }
        }
    }

    description?.takeIf(String::isNotBlank)?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = EdgePadding, vertical = 4.dp),
        )
    }
    TrackDetails(
        stats = profile.stats,
        hasTime = profile.hasTime,
        hasElevation = profile.hasElevation,
        modifier = Modifier.padding(horizontal = EdgePadding, vertical = 4.dp),
        // Only a recording overrides the count.
        complete = pointCount != null,
        pointCount = pointCount,
    )

    Spacer(Modifier.height(20.dp))

    ChartSection(
        title = stringResource(R.string.chart_elevation),
        modifier = Modifier.padding(horizontal = EdgePadding),
    ) {
        if (!profile.hasElevation) {
            Unavailable(stringResource(R.string.chart_elevation_empty))
            return@ChartSection
        }
        val color = chartColors.elevation
        val series = remember(profile, color) {
            ChartSeries(
                x = xValues,
                y = profile.elevationMeters,
                segmentStartIndices = profile.points.segmentStarts(),
                color = color,
            )
        }
        val yScale = remember(series, formatters) { series.yScale(formatters.elevationPerMeter, false) }
        ProfileChart(
            series = series,
            xScale = xScale,
            yScale = yScale,
            formatX = formatX,
            formatY = remember(formatters, yScale) { formatters.elevationAxisFor(yScale.step) },
            selectedIndex = selectedIndex,
            onSelectedIndexChange = onSelectedIndexChange,
            onZoom = onZoom,
            // Undoing a pinch otherwise takes another pinch.
            zoomed = zoomed != null,
            onScroll = onScroll,
            onResetZoom = { zoomed = null },
            axisGroup = axisGroup,
            contentDescription = stringResource(R.string.chart_elevation),
            breakLabel = null,
            formatValue = elevationValue,
            formatPosition = positionValue,
        )
    }

    Spacer(Modifier.height(32.dp))
}

/** Name beside the route swatch, tying the sheet to one of several overlaid routes. */
@Composable
private fun SheetTitle(
    name: String,
    routeColor: Color,
    actions: TrackActions?,
    onClose: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(TitleDotSize).clip(CircleShape).background(routeColor))
        Spacer(Modifier.width(12.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = if (isLargeText()) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        actions?.let {
            TrackMenu(
                it.onRename,
                it.onShare,
                it.onDelete,
                onMap = it.onMap,
                onToggleMap = it.onToggleMap,
                onClean = it.onClean,
            )
        }
        onClose?.let {
            IconButton(onClick = it) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.track_close))
            }
        }
    }
}

/** Sized like the peek so the sheet does not jump open. */
@Composable
internal fun TrackSheetLoading(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = TrackSheetPeekHeight)
            .padding(horizontal = EdgePadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        CircularProgressIndicator(Modifier.size(20.dp))
        Text(stringResource(R.string.track_loading), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ChartSection(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(4.dp))
        content()
    }
}

/** Details and chart outline awaiting data, so a new recording's sheet still opens onto something. */
@Composable
private fun EmptyProfile(pointCount: Int?) {
    TrackDetails(
        stats = null,
        hasTime = false,
        hasElevation = false,
        complete = true,
        pointCount = pointCount,
        modifier = Modifier.padding(horizontal = EdgePadding, vertical = 4.dp),
    )
    Spacer(Modifier.height(20.dp))
    ChartSection(
        title = stringResource(R.string.chart_elevation),
        modifier = Modifier.padding(horizontal = EdgePadding),
    ) {
        EmptyChart(stringResource(R.string.chart_waiting))
    }
    Spacer(Modifier.height(32.dp))
}

@Composable
private fun Unavailable(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 24.dp),
    )
}

private val TitleDotSize = 16.dp
