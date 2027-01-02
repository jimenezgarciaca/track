package dev.samuelq.gpx.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.samuelq.gpx.ui.theme.routePalette
import dev.samuelq.gpx.ui.theme.slot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.samuelq.gpx.R
import dev.samuelq.gpx.data.db.TrackEntity
import dev.samuelq.gpx.data.track.isTitledByStart
import dev.samuelq.gpx.data.track.title
import dev.samuelq.gpx.ui.BackButton
import dev.samuelq.gpx.ui.BarInsets
import dev.samuelq.gpx.ui.EmptyPage
import dev.samuelq.gpx.ui.format.Formatters
import dev.samuelq.gpx.ui.format.LocalFormatters
import dev.samuelq.gpx.ui.screenSnackbars
import java.time.Instant
import kotlinx.coroutines.launch

/** Every track, newest first: a tap opens it on the map, and the bar imports more. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenTrack: (Long) -> Unit,
    onImportedTrack: (Long) -> Unit,
    onBack: () -> Unit,
    viewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory),
) {
    val listing by viewModel.listing.collectAsStateWithLifecycle()
    val inArea by viewModel.inArea.collectAsStateWithLifecycle()
    val snackbars = screenSnackbars()
    // Not stringResource: the collector below outlives a configuration change.
    val resources = LocalResources.current

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> viewModel.import(uris) }
    val import = { picker.launch(arrayOf("*/*")) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            fun say(message: String) = launch { snackbars.say(message) }
            when (event) {
                is LibraryEvent.Imported -> onImportedTrack(event.id)
                is LibraryEvent.Say -> say(resources.getString(event.text))
                is LibraryEvent.ImportedAll -> say(
                    if (event.imported == event.requested) {
                        resources.getQuantityString(R.plurals.library_imported_all, event.imported, event.imported)
                    } else {
                        resources.getString(R.string.library_imported_some, event.imported, event.requested)
                    },
                )
                else -> Unit
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbars.host) },
        floatingActionButton = {
            if ((listing?.total ?: 0) > 0) {
                ExtendedFloatingActionButton(
                    onClick = import,
                    icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    text = { Text(stringResource(R.string.library_import_short)) },
                )
            }
        },
        topBar = {
            TopAppBar(
                windowInsets = BarInsets,
                title = { Text(stringResource(R.string.library_title), Modifier.semantics { heading() }) },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    listing?.tracks?.takeIf { it.isNotEmpty() }?.let { tracks ->
                        MapAllMenu(
                            filtered = inArea,
                            onShowAll = { viewModel.changeVisibility(tracks.map { it.id }.toSet(), BulkVisibility.SHOW) },
                            onHideAll = { viewModel.changeVisibility(tracks.map { it.id }.toSet(), BulkVisibility.HIDE) },
                        )
                    }
                },
            )
        },
    ) { padding ->
        val tracks = listing?.tracks
        when {
            // Not loaded yet: blank rather than a flash of the empty state.
            tracks == null -> Unit
            listing?.total == 0 -> EmptyPage(
                title = stringResource(R.string.library_empty_title),
                body = stringResource(R.string.library_empty_body),
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                Button(onClick = import) { Text(stringResource(R.string.library_import)) }
            }
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                // Room under the last row for the import button.
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 88.dp,
                ),
            ) {
                // What the map showed on the way here; without it there's nothing to filter by.
                if (viewModel.area != null) {
                    item(key = "area") {
                        FilterChip(
                            selected = inArea,
                            onClick = { viewModel.setInArea(!inArea) },
                            label = { Text(stringResource(R.string.library_filter_area)) },
                            leadingIcon = {
                                Icon(
                                    painterResource(if (inArea) R.drawable.ic_check else R.drawable.ic_fit),
                                    contentDescription = null,
                                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                                )
                            },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
                if (tracks.isEmpty()) {
                    item(key = "none") {
                        Text(
                            text = stringResource(R.string.library_filter_area_empty),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                items(tracks, key = TrackEntity::id) { track ->
                    TrackRow(
                        track,
                        color = routePalette().slot(track.color.ordinal),
                        onOpen = { onOpenTrack(track.id) },
                        onToggleMap = { viewModel.setVisible(track.id, !track.visible) },
                    )
                }
            }
        }
    }
}

/** Show every track listed on the map, or none of them. */
@Composable
private fun MapAllMenu(filtered: Boolean, onShowAll: () -> Unit, onHideAll: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.library_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(if (filtered) R.string.library_map_show_these else R.string.library_map_show_all)) },
                onClick = {
                    open = false
                    onShowAll()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(if (filtered) R.string.library_map_hide_these else R.string.library_map_hide_all)) },
                onClick = {
                    open = false
                    onHideAll()
                },
            )
        }
    }
}

/** Its map colour, name, then when, how far and how long; the eye keeps it on the map. */
@Composable
private fun TrackRow(track: TrackEntity, color: Color, onOpen: () -> Unit, onToggleMap: () -> Unit) {
    val formatters = LocalFormatters.current
    val details = remember(track, formatters) {
        // An unnamed recording's title is already its date.
        val date = track.startedAtEpochMillis
            ?.takeUnless { track.isTitledByStart }
            ?.let { formatters.longDate(Instant.ofEpochMilli(it)) }
        val duration = track.totalSeconds.takeIf { it > 0 }?.let { Formatters.duration(it) }
        listOfNotNull(date, formatters.distance(track.distanceMeters), duration).joinToString(Formatters.SEPARATOR)
    }
    ListItem(
        headlineContent = { Text(track.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(details) },
        leadingContent = {
            Box(Modifier.size(14.dp).clip(CircleShape).background(if (track.visible) color else color.copy(alpha = 0.35f)))
        },
        trailingContent = {
            val label = stringResource(R.string.library_show_on_map, track.title)
            FilledTonalIconToggleButton(
                checked = track.visible,
                onCheckedChange = { onToggleMap() },
                modifier = Modifier.semantics { contentDescription = label },
            ) {
                Icon(painterResource(R.drawable.ic_visibility), contentDescription = null)
            }
        },
        modifier = Modifier.clickable(onClickLabel = stringResource(R.string.library_open_on_map), onClick = onOpen),
    )
}
