package com.ojitos369.lumaloop.ui.screens

import androidx.activity.ComponentActivity
import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yalantis.ucrop.UCrop
import com.ojitos369.lumaloop.preferences.SharedPreferencesManager
import com.ojitos369.lumaloop.ui.components.BotleryActionItem
import com.ojitos369.lumaloop.ui.components.BotleryBottomZone
import com.ojitos369.lumaloop.ui.components.BotleryCollapsibleBar
import com.ojitos369.lumaloop.ui.components.BotleryColumnLevels
import com.ojitos369.lumaloop.ui.components.BotleryMediaGrid
import com.ojitos369.lumaloop.ui.components.BotleryMediaViewer
import com.ojitos369.lumaloop.ui.components.BotlerySelectionActionBar
import com.ojitos369.lumaloop.ui.components.BotlerySelectionTopBar
import com.ojitos369.lumaloop.ui.components.CropHelper
import com.ojitos369.lumaloop.ui.components.HiddenTagsBottomSheet
import com.ojitos369.lumaloop.ui.components.LoadingOverlay
import com.ojitos369.lumaloop.ui.components.TagFilterBottomSheet
import com.ojitos369.lumaloop.ui.components.TagFilterModeBottomSheet
import com.ojitos369.lumaloop.ui.components.ThumbnailRatioBottomSheet
import com.ojitos369.lumaloop.ui.components.WatchVideoEditorDialog
import com.ojitos369.lumaloop.ui.components.registerGridScrollToTop
import com.ojitos369.lumaloop.ui.utils.WatchRepo
import android.widget.Toast
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, coil.annotation.ExperimentalCoilApi::class)
@Composable
fun GalleryScreen(
        sharedUris: List<Uri>? = null,
        activity: ComponentActivity,
        albumName: String = "LumaLoop",
        isWatch: Boolean = false,
        onGestureLockChanged: (Boolean) -> Unit = {},
        viewModel: GalleryViewModel =
                viewModel(
                        key = if (isWatch) "watch_gallery" else "phone_gallery",
                        factory =
                                GalleryViewModelFactory(
                                        activity,
                                        SharedPreferencesManager(
                                                activity.getSharedPreferences(
                                                        if (isWatch)
                                                                "${activity.packageName}_watch_preferences"
                                                        else "${activity.packageName}_preferences",
                                                        Activity.MODE_PRIVATE
                                                )
                                        ),
                                        albumName
                                )
                )
) {
    val uiState by viewModel.uiState.collectAsState()

    // Viewer (overlay a pantalla completa) y registro de límites de celdas para su animación de origen
    var viewerUri by remember { mutableStateOf<Uri?>(null) }
    val itemBoundsRegistry = remember { mutableStateMapOf<Uri, Rect>() }
    val gridState = rememberLazyGridState()
    registerGridScrollToTop(gridState)

    // Crop state
    var uriToCrop by rememberSaveable { mutableStateOf<Uri?>(null) }

    // Diálogos / hojas
    var showTagDialog by remember { mutableStateOf(false) }
    var tagFromViewer by remember { mutableStateOf(false) }
    var showTagFilterSheet by remember { mutableStateOf(false) }
    var showTagFilterModeSheet by remember { mutableStateOf(false) }
    var showHiddenTagsSheet by remember { mutableStateOf(false) }
    var showRatioSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var deleteFromViewer by remember { mutableStateOf(false) }

    // Búsqueda en tiempo real (nombre o tag)
    var query by rememberSaveable { mutableStateOf("") }
    var barExpanded by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    // Watch mode state (Sync + video editor)
    val watchSyncScope = rememberCoroutineScope()
    var watchSyncInProgress by remember { mutableStateOf(false) }
    var videoEditTarget by remember { mutableStateOf<Uri?>(null) }

    fun syncToWatch() {
        if (watchSyncInProgress) return
        watchSyncInProgress = true
        val allUris = uiState.mediaItems.map { it.uri }
        Toast.makeText(activity, "Syncing ${allUris.size} items to watch...", Toast.LENGTH_SHORT).show()
        watchSyncScope.launch {
            val result = WatchRepo.syncAllToWatch(activity, allUris)
            val message = when (result) {
                is WatchRepo.PushResult.Success -> "Watch synced: ${result.items} items sent"
                is WatchRepo.PushResult.NoWatchConnected -> "No watch connected"
                is WatchRepo.PushResult.Error -> "Sync error: ${result.message}"
            }
            Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
            watchSyncInProgress = false
        }
    }

    val prefs = remember {
        activity.getSharedPreferences("${activity.packageName}_preferences", Activity.MODE_PRIVATE)
    }

    // Columnas y relación de aspecto persistidas (gallery_columns / thumbnail_ratio)
    var columns by remember {
        val saved = prefs.getInt("gallery_columns", 3)
        mutableStateOf(BotleryColumnLevels.minByOrNull { abs(it - saved) } ?: 3)
    }
    var thumbRatio by remember { mutableStateOf(prefs.getString("thumbnail_ratio", "3:4") ?: "3:4") }
    val thumbnailAspectRatio = remember(thumbRatio) {
        val parts = thumbRatio.split(":")
        val w = parts.getOrNull(0)?.toFloatOrNull()
        val h = parts.getOrNull(1)?.toFloatOrNull()
        if (w != null && h != null && h > 0f) w / h else 0.75f
    }

    // Media picker launcher
    val pickMediaLauncher =
            rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.PickMultipleVisualMedia(),
                    onResult = { uris ->
                        if (uris.isNotEmpty()) {
                            viewModel.addMediaItems(uris)
                        }
                    }
            )

    // Permission launcher
    val permissionLauncher =
            rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { permissions ->
                val allGranted = permissions.values.all { it }
                if (allGranted) {
                    Log.d("GalleryScreen", "Storage permissions granted")
                    // Reload now that we can read MediaStore — the ViewModel's
                    // initial load ran before the grant and found nothing.
                    viewModel.loadMediaItems()
                } else {
                    Log.w("GalleryScreen", "Storage permissions denied")
                    // TODO: Show explanation to user
                }
            }

    // Request permissions on first launch
    val permissions =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
            } else {
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            }

    LaunchedEffect(Unit) {
        // Check if permissions already granted
        val needsPermission =
                permissions.any {
                    activity.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
                }

        if (needsPermission) {
            permissionLauncher.launch(permissions)
        }
    }

    // Re-read tag filter settings whenever the screen resumes. The Settings
    // screen uses its own ViewModel, so a filter-mode change made there would
    // otherwise stay invisible here until a full reload.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // Instant filter refresh (Settings uses a separate ViewModel)...
                viewModel.refreshFilterSettings()
                // ...plus a full reload so imported tags/backups and new files
                // in the album show up without restarting the app.
                viewModel.loadMediaItems(preserveSelection = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Handle shared media from intent - delegate to ViewModel
    LaunchedEffect(sharedUris) {
        if (!sharedUris.isNullOrEmpty()) {
            viewModel.processSharedMedia(sharedUris)
        }
    }
    val coroutineScope = rememberCoroutineScope()

    // Pending overwrite state for permission requests
    var pendingOverwrite by remember { mutableStateOf<Pair<Uri, Uri>?>(null) }

    // Intent sender launcher for RecoverableSecurityException
    val intentSenderLauncher =
            rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartIntentSenderForResult()
            ) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    pendingOverwrite?.let { (sourceUri, targetUri) ->
                        coroutineScope.launch {
                            try {
                                // Retry overwrite
                                withContext(Dispatchers.IO) {
                                    activity.contentResolver.openInputStream(sourceUri)?.use { input
                                        ->
                                        activity.contentResolver.openOutputStream(targetUri, "w")
                                                ?.use { output -> input.copyTo(output) }
                                    }
                                    // Delete temp file
                                    try {
                                        File(sourceUri.path!!).delete()
                                    } catch (e: Exception) {}
                                }

                                // Force update
                                try {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                        val values =
                                                ContentValues().apply {
                                                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                                                }
                                        activity.contentResolver.update(
                                                targetUri,
                                                values,
                                                null,
                                                null
                                        )
                                        values.clear()
                                        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                                        activity.contentResolver.update(
                                                targetUri,
                                                values,
                                                null,
                                                null
                                        )
                                    }
                                } catch (e: Exception) {
                                    Log.e("GalleryScreen", "Failed to update metadata", e)
                                }

                                delay(500)
                                viewModel.loadMediaItems()
                                Log.d(
                                        "GalleryScreen",
                                        "Overwrite successful after permission grant"
                                )
                            } catch (e: Exception) {
                                Log.e(
                                        "GalleryScreen",
                                        "Failed to overwrite after permission grant",
                                        e
                                )
                            }
                            pendingOverwrite = null
                        }
                    }
                } else {
                    pendingOverwrite = null
                }
            }

    // MediaStore Delete Request Launcher
    val deleteRequestLauncher =
            rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartIntentSenderForResult()
            ) { result ->
                viewModel.onPendingDeleteResult(result.resultCode == Activity.RESULT_OK)
            }

    // Launch delete request when it appears in state
    LaunchedEffect(uiState.pendingDeleteIntent) {
        uiState.pendingDeleteIntent?.let { intentSender ->
            val intentRequest = IntentSenderRequest.Builder(intentSender).build()
            deleteRequestLauncher.launch(intentRequest)
        }
    }

    // Launcher for MANAGE_EXTERNAL_STORAGE intent
    val manageStorageLauncher =
            rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
            ) {
                // Check if permission is granted after returning from settings
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    if (android.os.Environment.isExternalStorageManager()) {
                        Log.d("GalleryScreen", "MANAGE_EXTERNAL_STORAGE granted")
                    } else {
                        Log.d("GalleryScreen", "MANAGE_EXTERNAL_STORAGE denied")
                    }
                }
            }

    // Crop launcher
    val cropLauncher =
            rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                Log.d("GalleryScreen", "Crop result code: ${result.resultCode}")
                if (result.resultCode == Activity.RESULT_OK) {
                    val resultUri = UCrop.getOutput(result.data!!)
                    Log.d("GalleryScreen", "Crop result URI: $resultUri, Target URI: $uriToCrop")

                    if (resultUri != null && uriToCrop != null) {
                        val targetUri = uriToCrop!!
                        coroutineScope.launch {
                            try {
                                Log.d("GalleryScreen", "Starting overwrite operation...")
                                // Overwrite original file
                                withContext(Dispatchers.IO) {
                                    try {
                                        val inputStream =
                                                activity.contentResolver.openInputStream(resultUri)
                                        var outputStream: java.io.OutputStream? = null
                                        try {
                                            outputStream =
                                                    activity.contentResolver.openOutputStream(
                                                            targetUri,
                                                            "w"
                                                    )
                                        } catch (e: Exception) {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                                                            e is
                                                                    android.app.RecoverableSecurityException
                                            ) {
                                                // If we have MANAGE_EXTERNAL_STORAGE, this
                                                // shouldn't happen, but just in case
                                                if (Build.VERSION.SDK_INT >=
                                                                Build.VERSION_CODES.R &&
                                                                !android.os.Environment
                                                                        .isExternalStorageManager()
                                                ) {
                                                    Log.d(
                                                            "GalleryScreen",
                                                            "Caught RecoverableSecurityException, requesting MANAGE_EXTERNAL_STORAGE"
                                                    )
                                                    val intent =
                                                            Intent(
                                                                    android.provider.Settings
                                                                            .ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION
                                                            )
                                                    intent.data =
                                                            Uri.parse(
                                                                    "package:${activity.packageName}"
                                                            )
                                                    manageStorageLauncher.launch(intent)
                                                    return@withContext
                                                }

                                                Log.d(
                                                        "GalleryScreen",
                                                        "Caught RecoverableSecurityException, requesting permission"
                                                )
                                                pendingOverwrite = resultUri to targetUri
                                                val intentSender =
                                                        e.userAction.actionIntent.intentSender
                                                val intent =
                                                        androidx.activity.result.IntentSenderRequest
                                                                .Builder(intentSender)
                                                                .build()
                                                intentSenderLauncher.launch(intent)
                                                return@withContext
                                            } else {
                                                Log.w(
                                                        "GalleryScreen",
                                                        "Failed to open output stream with 'w', trying 'wt'",
                                                        e
                                                )
                                                try {
                                                    outputStream =
                                                            activity.contentResolver
                                                                    .openOutputStream(
                                                                            targetUri,
                                                                            "wt"
                                                                    )
                                                } catch (e2: Exception) {
                                                    Log.e(
                                                            "GalleryScreen",
                                                            "Failed to open output stream with 'wt'",
                                                            e2
                                                    )
                                                }
                                            }
                                        }

                                        if (inputStream != null && outputStream != null) {
                                            inputStream.use { input ->
                                                outputStream.use { output -> input.copyTo(output) }
                                            }
                                            Log.d("GalleryScreen", "File overwritten successfully")

                                            // Delete temp file
                                            try {
                                                File(resultUri.path!!).delete()
                                            } catch (e: Exception) {}

                                            // Force update
                                            withContext(Dispatchers.Main) {
                                                // Force MediaStore update for the original URI
                                                // Use MediaScannerConnection to force a re-scan of
                                                // the file
                                                val path =
                                                        com.ojitos369.lumaloop.ui
                                                                .utils.MediaStoreHelper
                                                                .getRealPathFromUri(
                                                                        activity,
                                                                        targetUri
                                                                )
                                                if (path != null) {
                                                    android.media.MediaScannerConnection.scanFile(
                                                            activity,
                                                            arrayOf(path),
                                                            arrayOf(
                                                                    "image/jpeg"
                                                            ), // Assuming JPEG for now, ideally get
                                                            // from MIME type
                                                            null
                                                    )
                                                    Log.d(
                                                            "GalleryScreen",
                                                            "Triggered MediaScannerConnection for $path"
                                                    )
                                                } else {
                                                    Log.w(
                                                            "GalleryScreen",
                                                            "Could not get real path for $targetUri, fallback to reload"
                                                    )
                                                }

                                                // Clear Coil cache to force immediate update
                                                val imageLoader = coil.Coil.imageLoader(activity)
                                                imageLoader.memoryCache?.remove(
                                                        coil.memory.MemoryCache.Key(
                                                                targetUri.toString()
                                                        )
                                                )
                                                imageLoader.diskCache?.remove(targetUri.toString())
                                                Log.d(
                                                        "GalleryScreen",
                                                        "Cleared Coil cache for $targetUri"
                                                )

                                                delay(1000) // Wait a bit longer for the scanner
                                                viewModel.loadMediaItems()
                                            }
                                        } else {
                                            Log.e(
                                                    "GalleryScreen",
                                                    "Failed to open streams. Input: $inputStream, Output: $outputStream"
                                            )
                                        }
                                    } catch (e: Exception) {
                                        Log.e("GalleryScreen", "Error in crop flow", e)
                                    }
                                }
                            } catch (e: Exception) {
                                Log.e("GalleryScreen", "Error in crop flow", e)
                            }
                        }
                    } else {
                        Log.e(
                                "GalleryScreen",
                                "Missing URIs. Result: $resultUri, Target: $uriToCrop"
                        )
                    }
                    uriToCrop = null
                } else if (result.resultCode == Activity.RESULT_CANCELED) {
                    Log.d("GalleryScreen", "Crop cancelled")
                    val resultUri = UCrop.getOutput(result.data ?: Intent())
                    if (resultUri != null) {
                        try {
                            File(resultUri.path!!).delete()
                        } catch (e: Exception) {}
                    }
                    uriToCrop = null
                } else {
                    Log.e("GalleryScreen", "Crop failed with result code: ${result.resultCode}")
                    uriToCrop = null
                }
            }

    // ---- Datos derivados ----
    val selected = uiState.selectedItems
    val selecting = selected.isNotEmpty()

    val filteredItems =
            remember(uiState.mediaItems, uiState.activeTags, uiState.hiddenTags, uiState.ignoredFilterTags, uiState.tagFilterMode) {
                val visibleItems = uiState.mediaItems.filter { item ->
                    item.tags.none { it in uiState.hiddenTags }
                }
                if (uiState.activeTags.isEmpty()) {
                    visibleItems
                } else {
                    visibleItems.filter { item ->
                        SharedPreferencesManager.matchesTagFilter(
                            item.tags, uiState.activeTags, uiState.ignoredFilterTags, uiState.tagFilterMode
                        )
                    }
                }
            }
    val displayItems =
            remember(filteredItems, query) {
                val q = query.trim()
                if (q.isEmpty()) filteredItems
                else filteredItems.filter { item ->
                    item.name.contains(q, ignoreCase = true) ||
                            item.tags.any { it.contains(q, ignoreCase = true) }
                }
            }
    val allSelected = displayItems.isNotEmpty() && displayItems.all { it.uri in selected }

    // El ViewModel solo expone toggle: aplica un conjunto objetivo alternando la diferencia simétrica.
    fun setSelection(target: Set<Uri>) {
        val current = viewModel.uiState.value.selectedItems
        ((current - target) + (target - current)).forEach { viewModel.toggleSelection(it) }
    }

    fun startCrop(uri: Uri) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            !android.os.Environment.isExternalStorageManager()
        ) {
            val intent = Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
            intent.data = Uri.parse("package:${activity.packageName}")
            manageStorageLauncher.launch(intent)
        } else {
            uriToCrop = uri
            CropHelper.launchCrop(activity, uri, cropLauncher)
        }
    }

    LaunchedEffect(viewerUri, uiState.selectedItems) {
        onGestureLockChanged(viewerUri != null || uiState.selectedItems.isNotEmpty())
    }
    // Al salir de la pantalla no se debe dejar el bloqueo activo
    DisposableEffect(Unit) { onDispose { onGestureLockChanged(false) } }

    LaunchedEffect(selecting) { if (selecting) { barExpanded = false; focusManager.clearFocus() } }
    BackHandler(enabled = viewerUri == null && (selecting || barExpanded)) {
        if (selecting) viewModel.deselectAll() else { barExpanded = false; focusManager.clearFocus() }
    }

    val topPadding by animateDpAsState(if (selecting) 52.dp else 0.dp, label = "grid-top-padding")

    fun sortLabel(base: String, desc: SortOption, asc: SortOption): String {
        val cur = uiState.sortOption
        return base + if (cur == desc) " (↓)" else if (cur == asc) " (↑)" else ""
    }
    fun toggleSort(desc: SortOption, asc: SortOption) {
        viewModel.setSortOption(if (uiState.sortOption == desc) asc else desc)
    }

    val menuActions = buildList {
        add(BotleryActionItem(Icons.Default.Add, "Añadir media") {
            pickMediaLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
            )
        })
        add(BotleryActionItem(Icons.Default.FilterList, "Filtrar tags") { showTagFilterSheet = true })
        add(BotleryActionItem(Icons.Default.Tune, "Modo de filtro") { showTagFilterModeSheet = true })
        add(BotleryActionItem(Icons.Default.VisibilityOff, "Tags ocultos") { showHiddenTagsSheet = true })
        add(BotleryActionItem(Icons.Default.CalendarToday, sortLabel("Ordenar: Fecha", SortOption.DATE_DESC, SortOption.DATE_ASC)) {
            toggleSort(SortOption.DATE_DESC, SortOption.DATE_ASC)
        })
        add(BotleryActionItem(Icons.Default.SortByAlpha, sortLabel("Ordenar: Nombre", SortOption.NAME_DESC, SortOption.NAME_ASC)) {
            toggleSort(SortOption.NAME_DESC, SortOption.NAME_ASC)
        })
        add(BotleryActionItem(Icons.AutoMirrored.Filled.Label, sortLabel("Ordenar: Tags", SortOption.TAG_COUNT_DESC, SortOption.TAG_COUNT_ASC)) {
            toggleSort(SortOption.TAG_COUNT_DESC, SortOption.TAG_COUNT_ASC)
        })
        add(BotleryActionItem(Icons.Default.AspectRatio, "Relación de aspecto") { showRatioSheet = true })
        if (isWatch) add(BotleryActionItem(Icons.Default.Sync, "Sync reloj") { syncToWatch() })
        if (uiState.activeTags.isNotEmpty() || query.isNotBlank()) {
            add(BotleryActionItem(Icons.Default.FilterListOff, "Limpiar filtros") {
                query = ""
                viewModel.clearTagFilters()
            })
        }
    }

    val singleSelectedVideo = if (isWatch) {
        uiState.mediaItems.filter { it.uri in selected }.takeIf { it.size == 1 && it.first().isVideo }?.firstOrNull()
    } else null

    val selectionActions = buildList {
        add(BotleryActionItem(Icons.AutoMirrored.Filled.Label, "Etiquetas") {
            tagFromViewer = false
            showTagDialog = true
        })
        if (isWatch) add(BotleryActionItem(Icons.Default.Sync, "Sync reloj") { syncToWatch() })
        if (singleSelectedVideo != null) {
            add(BotleryActionItem(Icons.Default.ContentCut, "Editar video") { videoEditTarget = singleSelectedVideo.uri })
        }
        add(BotleryActionItem(Icons.Default.Delete, "Eliminar") {
            deleteFromViewer = false
            showDeleteConfirm = true
        })
    }

    // ---- UI ----
    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (displayItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                        text = when {
                            query.isNotBlank() -> "No items match the search"
                            uiState.activeTags.isEmpty() -> "No media. Tap + to add images or videos"
                            else -> "No items match the selected tags"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            BotleryMediaGrid(
                    items = displayItems,
                    columns = columns,
                    onColumnsChange = {
                        columns = it
                        prefs.edit().putInt("gallery_columns", it).apply()
                    },
                    gridState = gridState,
                    contentPadding = PaddingValues(top = topPadding, bottom = 84.dp),
                    selectedUris = selected,
                    thumbnailAspectRatio = thumbnailAspectRatio,
                    onTapItem = { item ->
                        if (viewModel.uiState.value.selectedItems.isNotEmpty()) viewModel.toggleSelection(item.uri)
                        else viewerUri = item.uri
                    },
                    onToggleSelection = { viewModel.toggleSelection(it) },
                    onRangeSelection = { setSelection(it) },
                    onListTouch = { barExpanded = false; focusManager.clearFocus() },
                    itemBoundsRegistry = itemBoundsRegistry,
            )
        }

        BotlerySelectionTopBar(
                visible = selecting,
                count = selected.size,
                allSelected = allSelected,
                onClose = { viewModel.deselectAll() },
                onToggleAll = {
                    if (allSelected) viewModel.deselectAll() else setSelection(displayItems.map { it.uri }.toSet())
                },
                modifier = Modifier.align(Alignment.TopCenter)
        )

        BotleryBottomZone(
                selecting = selecting,
                modifier = Modifier.align(Alignment.BottomCenter),
                selection = { BotlerySelectionActionBar(actions = selectionActions) },
                content = {
                    BotleryCollapsibleBar(
                            expanded = barExpanded,
                            onExpand = { barExpanded = true },
                            text = query,
                            onTextChange = {
                                // Chip colapsado "quitar filtro" llama con "" y query vacío: limpia tags
                                if (it.isEmpty() && query.isEmpty() && uiState.activeTags.isNotEmpty()) {
                                    viewModel.clearTagFilters()
                                }
                                query = it
                            },
                            menuActions = menuActions,
                            activeFilter = when {
                                query.isNotBlank() -> query
                                uiState.activeTags.isNotEmpty() -> "${uiState.activeTags.size} tags"
                                else -> ""
                            },
                            onSubmit = { barExpanded = false; focusManager.clearFocus() },
                    )
                }
        )

        viewerUri?.let { uri ->
            val muteVideos = remember(uri) { prefs.getBoolean("mute_videos", false) }
            BotleryMediaViewer(
                    items = displayItems,
                    initialUri = uri,
                    muteVideos = muteVideos,
                    isWatch = isWatch,
                    originBounds = itemBoundsRegistry[uri],
                    onDismiss = { viewerUri = null },
                    onEditTags = { item ->
                        setSelection(setOf(item.uri))
                        tagFromViewer = true
                        showTagDialog = true
                    },
                    onCropImage = { item -> startCrop(item.uri) },
                    onEditWatchVideo = if (isWatch) ({ item -> videoEditTarget = item.uri }) else null,
                    onDeleteItem = { item ->
                        setSelection(setOf(item.uri))
                        deleteFromViewer = true
                        showDeleteConfirm = true
                    },
            )
        }
    }

    // Loading overlay with progress
    LoadingOverlay(
            isVisible = uiState.isLoading,
            title = uiState.loadingTitle,
            currentFileName = uiState.currentFileName,
            processedFiles = uiState.processedFiles,
            totalFiles = uiState.totalFiles,
            progress = uiState.loadingProgress
    )

    videoEditTarget?.let { target ->
        WatchVideoEditorDialog(
            activity = activity,
            uri = target,
            onDismiss = { videoEditTarget = null },
            onSaved = { newUri ->
                videoEditTarget = null
                watchSyncScope.launch {
                    val exported = newUri.path?.let { File(it) }
                    val albumUri = exported?.let { WatchRepo.addFileToWatchAlbum(activity, it) }
                    exported?.delete()
                    if (albumUri != null) {
                        viewModel.removeAfterMove(listOf(target))
                        Toast.makeText(activity, "Video edited. Tap Sync to send", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(activity, "Could not save edited video", Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }

    if (showTagDialog) {
        val selectedItemsTags = uiState.mediaItems
            .filter { it.uri in uiState.selectedItems }
            .flatMap { it.tags }
            .toSet()

        TagManagementDialog(
            availableTags = uiState.availableTags,
            selectedItemsTags = selectedItemsTags,
            onAddTag = viewModel::addTagToSelected,
            onRemoveTag = viewModel::removeTagFromSelected,
            onAutotag = {
                viewModel.performAutoTag(uiState.selectedItems.toList())
            },
            onDismiss = {
                showTagDialog = false
                // Si venía del visor la selección fue temporal
                if (tagFromViewer) { tagFromViewer = false; viewModel.deselectAll() }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = {
                showDeleteConfirm = false
                if (deleteFromViewer) { deleteFromViewer = false; viewModel.deselectAll() }
            },
            title = { Text("Delete selected?") },
            text = { Text("${selected.size} item(s) will be permanently deleted.") },
            confirmButton = {
                Button(onClick = {
                    showDeleteConfirm = false
                    deleteFromViewer = false
                    viewerUri = null
                    viewModel.removeSelectedItems()
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    if (deleteFromViewer) { deleteFromViewer = false; viewModel.deselectAll() }
                }) { Text("Cancel") }
            }
        )
    }

    if (uiState.showAutotagPrompt) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissAutotagPrompt() },
            title = { Text("Autotag New Media?") },
            text = { Text("Do you want to automatically assign tags from your catalog to the newly added media?") },
            confirmButton = {
                Button(onClick = { viewModel.performAutoTag() }) { Text("Perform Autotag") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissAutotagPrompt() }) { Text("Skip") }
            }
        )
    }

    if (showTagFilterSheet) {
        TagFilterBottomSheet(
            availableTags = uiState.availableTags,
            activeTags = uiState.activeTags,
            onToggleTag = { tag -> viewModel.toggleTagFilter(tag) },
            onClearAll = { viewModel.clearTagFilters() },
            onDismiss = { showTagFilterSheet = false }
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

    if (showRatioSheet) {
        ThumbnailRatioBottomSheet(
            selectedRatio = thumbRatio,
            onRatioSelected = {
                thumbRatio = it
                prefs.edit().putString("thumbnail_ratio", it).apply()
            },
            onDismiss = { showRatioSheet = false }
        )
    }
}


@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TagManagementDialog(
    availableTags: Set<String>,
    selectedItemsTags: Set<String>,
    onAddTag: (String) -> Unit,
    onRemoveTag: (String) -> Unit,
    onAutotag: () -> Unit,
    onDismiss: () -> Unit
) {
    var newTagText by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    
    // Sort tags alphabetically only (stable order, don't move selected to top)
    val allTags = remember(availableTags) {
        availableTags.toList().sortedWith(
            compareBy<String> { it != "Images" && it != "Videos" }.thenBy { it.lowercase() }
        )
    }
    
    val filteredTags = remember(allTags, searchQuery) {
        if (searchQuery.isBlank()) allTags
        else allTags.filter { it.lowercase().contains(searchQuery.lowercase()) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Manage Tags",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Row {
                        IconButton(onClick = onAutotag) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = "Autotag")
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                
                // Add new tag section
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newTagText,
                        onValueChange = { newTagText = it },
                        label = { Text("New tag") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalIconButton(
                        onClick = {
                            if (newTagText.isNotBlank()) {
                                val tags = newTagText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                                tags.forEach { onAddTag(it) }
                                newTagText = ""
                            }
                        }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add tag")
                    }
                }
                
                Spacer(modifier = Modifier.height(12.dp))
                
                // Search field
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search tags...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Selected tags summary
                if (selectedItemsTags.isNotEmpty()) {
                    Text(
                        text = "Selected (${selectedItemsTags.size}):",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        selectedItemsTags.sorted().forEach { tag ->
                            InputChip(
                                selected = true,
                                onClick = { onRemoveTag(tag) },
                                label = { Text(tag) },
                                trailingIcon = {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Remove",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // All tags grid
                Text(
                    text = "All Tags:",
                    style = MaterialTheme.typography.labelMedium
                )
                
                Spacer(modifier = Modifier.height(8.dp))
                
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        filteredTags.forEach { tag ->
                            val isSelected = tag in selectedItemsTags
                            val isSystemTag = tag == "Images" || tag == "Videos"
                            
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    if (isSelected) onRemoveTag(tag) else onAddTag(tag)
                                },
                                label = { Text(tag) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = when {
                                            isSystemTag && tag == "Images" -> Icons.Default.Image
                                            isSystemTag && tag == "Videos" -> Icons.Default.Videocam
                                            isSelected -> Icons.Default.Check
                                            else -> Icons.AutoMirrored.Filled.Label
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            )
                        }
                    }
                    
                    if (filteredTags.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No tags found",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                
                // Done button
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Done")
                }
            }
        }
    }
}
