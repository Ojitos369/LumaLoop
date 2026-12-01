package com.ojitos369.lumaloop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.preference.PreferenceManager
import com.ojitos369.lumaloop.preferences.SharedPreferencesManager
import com.ojitos369.lumaloop.BuildConfig
import com.ojitos369.lumaloop.ui.components.DisplayModeBottomSheet
import com.ojitos369.lumaloop.ui.components.IntervalBottomSheet
import com.ojitos369.lumaloop.ui.components.PlaybackOrderBottomSheet
import com.ojitos369.lumaloop.ui.components.ThumbnailRatioBottomSheet
import com.ojitos369.lumaloop.ui.components.TagFilterModeBottomSheet
import com.ojitos369.lumaloop.ui.components.HiddenTagsBottomSheet
import com.ojitos369.lumaloop.ui.utils.WatchRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 8.dp, top = 24.dp, bottom = 8.dp)
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(vertical = 4.dp),
        content = content
    )
}

@Composable
private fun transparentListItemColors() = ListItemDefaults.colors(
    containerColor = Color.Transparent
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
        viewModel: SettingsViewModel =
                viewModel(
                        factory =
                                SettingsViewModelFactory(
                                        SharedPreferencesManager(
                                                // Use default SharedPreferences to match
                                                // WallpaperPreferencesFragment
                                                PreferenceManager.getDefaultSharedPreferences(
                                                        LocalContext.current
                                                )
                                        )
                                )
                )
) {

    val uiState by viewModel.uiState.collectAsState()
    var transitionDuration by remember(uiState.transitionDuration) {
        mutableFloatStateOf(uiState.transitionDuration.toFloat())
    }

    // Re-read prefs each time this screen is shown (gallery may have
    // changed columns/ratio via pinch-zoom since the ViewModel was created)
    LaunchedEffect(Unit) { viewModel.refresh() }

    var showIntervalSheet by remember { mutableStateOf(false) }
    var showPlaybackOrderSheet by remember { mutableStateOf(false) }
    var showDisplayModeSheet by remember { mutableStateOf(false) }
    var showThumbnailRatioSheet by remember { mutableStateOf(false) }
    var showTagFilterModeSheet by remember { mutableStateOf(false) }
    var showHiddenTagsSheet by remember { mutableStateOf(false) }
    var showIgnoredTagsSheet by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var watchEnabled by remember { mutableStateOf(WatchRepo.isEnabled(context)) }
    var watchInterval by remember { mutableStateOf(WatchRepo.interval(context)) }
    var watchShuffle by remember { mutableStateOf(WatchRepo.shuffle(context)) }
    var watchShowDate by remember { mutableStateOf(WatchRepo.showDate(context)) }
    var watchShowComplications by remember { mutableStateOf(WatchRepo.showComplications(context)) }
    var watchClockPosition by remember { mutableStateOf(WatchRepo.clockPosition(context)) }
    var watchAmbientMedia by remember { mutableStateOf(WatchRepo.ambientMedia(context)) }
    var showWatchIntervalSheet by remember { mutableStateOf(false) }

    Column(
            modifier =
                    Modifier.fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .statusBarsPadding()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        // Header
        Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 16.dp)
        )

        SettingsSection(title = "Wallpaper") {
            // Interval Setting
            ListItem(
                    colors = transparentListItemColors(),
                    headlineContent = { Text("Slideshow Interval") },
                    supportingContent = { Text("${uiState.interval} seconds between images") },
                    leadingContent = {
                        Icon(
                                Icons.Default.Timer,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) },
                    modifier = Modifier.clickable { showIntervalSheet = true }
            )

            // Transition Duration Setting
            ListItem(
                    colors = transparentListItemColors(),
                    headlineContent = { Text("Cross-fade Transition Speed") },
                    supportingContent = { Text("${transitionDuration.toInt()} ms") },
                    leadingContent = {
                        Icon(
                                Icons.Default.Movie,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                        )
                    }
            )
            Slider(
                    value = transitionDuration,
                    onValueChange = { transitionDuration = it },
                    valueRange = 0f..3000f,
                    steps = 5,
                    onValueChangeFinished = { viewModel.setTransitionDuration(transitionDuration.toInt()) },
                    modifier = Modifier.padding(horizontal = 24.dp)
            )

            // Mute Setting
            ListItem(
                    colors = transparentListItemColors(),
                    headlineContent = { Text("Mute Videos") },
                    supportingContent = { Text("Play videos without sound") },
                    leadingContent = {
                        Icon(
                                if (uiState.muteVideos) Icons.Default.VolumeOff
                                else Icons.Default.VolumeUp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    trailingContent = {
                        Switch(
                                checked = uiState.muteVideos,
                                onCheckedChange = { viewModel.setMuteVideos(it) }
                        )
                    }
            )

            // Order Setting
            ListItem(
                    colors = transparentListItemColors(),
                    headlineContent = { Text("Playback Order") },
                    supportingContent = { Text(uiState.playbackOrder) },
                    leadingContent = {
                        Icon(
                                Icons.Default.Shuffle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) },
                    modifier = Modifier.clickable { showPlaybackOrderSheet = true }
            )

            // Display Mode Setting
            ListItem(
                    colors = transparentListItemColors(),
                    headlineContent = { Text("Display Mode") },
                    supportingContent = { Text(uiState.displayMode) },
                    leadingContent = {
                        Icon(
                                Icons.Default.AspectRatio,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) },
                    modifier = Modifier.clickable { showDisplayModeSheet = true }
            )

            // Swipe to Change Setting
            ListItem(
                    colors = transparentListItemColors(),
                    headlineContent = { Text("Swipe to Change") },
                    supportingContent = { Text("Swipe screen to change wallpaper") },
                    leadingContent = {
                        Icon(
                                Icons.Default.Swipe,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    trailingContent = {
                        Switch(
                                checked = uiState.swipeToChange,
                                onCheckedChange = { viewModel.setSwipeToChange(it) }
                        )
                    }
            )
        }

        SettingsSection(title = "Gallery") {
            // Thumbnail Ratio Setting
            ListItem(
                    colors = transparentListItemColors(),
                    headlineContent = { Text("Thumbnail Aspect Ratio") },
                    supportingContent = { Text(uiState.thumbnailRatio) },
                    leadingContent = {
                        Icon(Icons.Default.PhotoSizeSelectLarge, contentDescription = null)
                    },
                    modifier = Modifier.clickable { showThumbnailRatioSheet = true }
            )

            // Gallery Columns Setting
            ListItem(
                    colors = transparentListItemColors(),
                    headlineContent = { Text("Gallery Columns") },
                    supportingContent = { Text("${uiState.galleryColumns} columns") },
                    leadingContent = {
                        Icon(Icons.Default.GridView, contentDescription = null)
                    }
            )
            Slider(
                    value = uiState.galleryColumns.toFloat(),
                    onValueChange = { viewModel.setGalleryColumns(it.toInt().coerceIn(2, 6)) },
                    valueRange = 2f..6f,
                    steps = 3,
                    modifier = Modifier.padding(horizontal = 24.dp)
            )

            // Tag Filter Mode Setting
            ListItem(
                    colors = transparentListItemColors(),
                    headlineContent = { Text("Tag Filter Mode") },
                    supportingContent = { Text("Mode: ${uiState.tagFilterMode}") },
                    leadingContent = {
                        Icon(Icons.Default.FilterList, contentDescription = null)
                    },
                    modifier = Modifier.clickable { showTagFilterModeSheet = true }
            )

            ListItem(
                    colors = transparentListItemColors(),
                    headlineContent = { Text("Hidden Tags") },
                    supportingContent = { Text("${uiState.hiddenTags.size} tags hidden") },
                    leadingContent = {
                        Icon(Icons.Default.VisibilityOff, contentDescription = null)
                    },
                    modifier = Modifier.clickable { showHiddenTagsSheet = true }
            )

            ListItem(
                    colors = transparentListItemColors(),
                    headlineContent = { Text("Ignored Filter Tags") },
                    supportingContent = { Text("${uiState.ignoredFilterTags.size} tags ignored by filters") },
                    leadingContent = {
                        Icon(Icons.Default.Block, contentDescription = null)
                    },
                    modifier = Modifier.clickable { showIgnoredTagsSheet = true }
            )

            // Auto-tag Setting
            ListItem(
                    colors = transparentListItemColors(),
                    headlineContent = { Text("Auto-tag") },
                    supportingContent = { Text("Automatically assign tags based on file names") },
                    leadingContent = {
                        Icon(Icons.Default.AutoFixHigh, contentDescription = null)
                    },
                    trailingContent = {
                        Switch(
                                checked = uiState.autoTagEnabled,
                                onCheckedChange = { viewModel.setAutoTagEnabled(it) }
                        )
                    }
            )
        }

        SettingsSection(title = "Smartwatch") {
            ListItem(
                    colors = transparentListItemColors(),
                    headlineContent = { Text("Enable Watch Features") },
                    supportingContent = {
                        Text("Watch gallery tab, watch face sync and streaming")
                    },
                    leadingContent = {
                        Icon(
                                Icons.Default.Watch,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    trailingContent = {
                        Switch(
                                checked = watchEnabled,
                                onCheckedChange = {
                                    watchEnabled = it
                                    WatchRepo.setEnabled(context, it)
                                    if (it) scope.launch { WatchRepo.pushAll(context) }
                                }
                        )
                    }
            )

            if (watchEnabled) {
                ListItem(
                        colors = transparentListItemColors(),
                        headlineContent = { Text("Watch Slideshow Interval") },
                        supportingContent = { Text("$watchInterval seconds per image (videos play fully)") },
                        leadingContent = { Icon(Icons.Default.Timer, contentDescription = null) },
                        trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) },
                        modifier = Modifier.clickable { showWatchIntervalSheet = true }
                )
                ListItem(
                        colors = transparentListItemColors(),
                        headlineContent = { Text("Watch Shuffle") },
                        supportingContent = { Text("Random playback order on the watch") },
                        leadingContent = { Icon(Icons.Default.Shuffle, contentDescription = null) },
                        trailingContent = {
                            Switch(
                                    checked = watchShuffle,
                                    onCheckedChange = {
                                        watchShuffle = it
                                        WatchRepo.setShuffle(context, it)
                                        scope.launch { WatchRepo.pushConfig(context) }
                                    }
                            )
                        }
                )
                ListItem(
                        colors = transparentListItemColors(),
                        headlineContent = { Text("Clock Position") },
                        supportingContent = { Text(watchClockPosition.replaceFirstChar { it.uppercase() }) },
                        leadingContent = { Icon(Icons.Default.Schedule, contentDescription = null) },
                        modifier = Modifier.clickable {
                            watchClockPosition = when (watchClockPosition) {
                                "top" -> "center"
                                "center" -> "bottom"
                                else -> "top"
                            }
                            WatchRepo.setClockPosition(context, watchClockPosition)
                            scope.launch { WatchRepo.pushConfig(context) }
                        }
                )
                ListItem(
                        colors = transparentListItemColors(),
                        headlineContent = { Text("Show Date") },
                        leadingContent = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                        trailingContent = {
                            Switch(
                                    checked = watchShowDate,
                                    onCheckedChange = {
                                        watchShowDate = it
                                        WatchRepo.setShowDate(context, it)
                                        scope.launch { WatchRepo.pushConfig(context) }
                                    }
                            )
                        }
                )
                ListItem(
                        colors = transparentListItemColors(),
                        headlineContent = { Text("Show Complications") },
                        supportingContent = { Text("Steps, battery, weather... pick sources in the watch face editor") },
                        leadingContent = { Icon(Icons.Default.Insights, contentDescription = null) },
                        trailingContent = {
                            Switch(
                                    checked = watchShowComplications,
                                    onCheckedChange = {
                                        watchShowComplications = it
                                        WatchRepo.setShowComplications(context, it)
                                        scope.launch { WatchRepo.pushConfig(context) }
                                    }
                            )
                        }
                )
                ListItem(
                        colors = transparentListItemColors(),
                        headlineContent = { Text("Media in Ambient Mode") },
                        supportingContent = { Text("Keep the frozen frame visible (dimmed) when the screen sleeps") },
                        leadingContent = { Icon(Icons.Default.Brightness4, contentDescription = null) },
                        trailingContent = {
                            Switch(
                                    checked = watchAmbientMedia,
                                    onCheckedChange = {
                                        watchAmbientMedia = it
                                        WatchRepo.setAmbientMedia(context, it)
                                        scope.launch { WatchRepo.pushConfig(context) }
                                    }
                            )
                        }
                )
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        // App Info
        Column(
                modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(20.dp)
        ) {
            Text(
                    text = "LumaLoop",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(bottom = 4.dp)
            )
            Text(
                    text = "Version ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                    text = "Dynamic wallpaper slideshow app",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(32.dp))
        Spacer(modifier = Modifier.navigationBarsPadding())
    }

    if (showWatchIntervalSheet) {
        IntervalBottomSheet(
                currentInterval = watchInterval,
                onDismiss = { showWatchIntervalSheet = false },
                onSave = { newInterval ->
                    watchInterval = newInterval.coerceAtLeast(5)
                    WatchRepo.setInterval(context, watchInterval)
                    scope.launch { WatchRepo.pushConfig(context) }
                }
        )
    }

    // Show interval bottom sheet
    if (showIntervalSheet) {
        IntervalBottomSheet(
                currentInterval = uiState.interval,
                onDismiss = { showIntervalSheet = false },
                onSave = { newInterval -> viewModel.setInterval(newInterval) }
        )
    }

    // Show playback order bottom sheet
    if (showPlaybackOrderSheet) {
        PlaybackOrderBottomSheet(
                currentOrder = uiState.playbackOrder,
                onDismiss = { showPlaybackOrderSheet = false },
                onSave = { newOrder ->
                    viewModel.setPlaybackOrder(newOrder)
                    showPlaybackOrderSheet = false
                }
        )
    }

    // Show display mode bottom sheet
    if (showDisplayModeSheet) {
        DisplayModeBottomSheet(
                currentMode = uiState.displayMode,
                onDismiss = { showDisplayModeSheet = false },
                onSave = { newMode ->
                    viewModel.setDisplayMode(newMode)
                    showDisplayModeSheet = false
                }
        )
    }

    if (showThumbnailRatioSheet) {
        ThumbnailRatioBottomSheet(
                selectedRatio = uiState.thumbnailRatio,
                onRatioSelected = { viewModel.setThumbnailRatio(it) },
                onDismiss = { showThumbnailRatioSheet = false }
        )
    }

    if (showTagFilterModeSheet) {
        TagFilterModeBottomSheet(
                currentMode = uiState.tagFilterMode,
                onDismiss = { showTagFilterModeSheet = false },
                onSave = { viewModel.setTagFilterMode(it) }
        )
    }

    if (showHiddenTagsSheet) {
        HiddenTagsBottomSheet(
                availableTags = uiState.availableTags,
                hiddenTags = uiState.hiddenTags,
                onDismiss = { showHiddenTagsSheet = false },
                onSave = { viewModel.setHiddenTags(it) }
        )
    }

    if (showIgnoredTagsSheet) {
        HiddenTagsBottomSheet(
                availableTags = uiState.availableTags,
                hiddenTags = uiState.ignoredFilterTags,
                onDismiss = { showIgnoredTagsSheet = false },
                onSave = { viewModel.setIgnoredFilterTags(it) },
                title = "Ignored Filter Tags",
                description = "These tags are not considered by any of the 8 filter methods."
        )
    }
}
