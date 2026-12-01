package com.ojitos369.lumaloop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.ui.graphics.Color
import com.ojitos369.lumaloop.preferences.SharedPreferencesManager
import com.ojitos369.lumaloop.ui.components.LoadingOverlay


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagCatalogScreen(
    preferencesManager: SharedPreferencesManager = SharedPreferencesManager.fromContext(LocalContext.current),
    onSearchBarExpandedChange: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val viewModel: TagCatalogViewModel = viewModel(
        factory = TagCatalogViewModelFactory(context, preferencesManager)
    )
    val uiState by viewModel.uiState.collectAsState()
    
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let {
            viewModel.exportTags(it)
            // Remember the folder so Import opens here next time.
            preferencesManager.setLastBackupUri(it.toString())
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = object : ActivityResultContracts.OpenDocument() {
            override fun createIntent(context: Context, input: Array<String>): Intent {
                val intent = super.createIntent(context, input)
                preferencesManager.getLastBackupUri()?.let {
                    intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(it))
                }
                return intent
            }
        }
    ) { uri ->
        uri?.let { viewModel.importTags(it) }
    }
    
    var showAddDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf<TagInfo?>(null) }
    var showDeleteConfirm by remember { mutableStateOf<TagInfo?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showOptionsMenu by remember { mutableStateOf(false) }
    var showAutotagConfirm by remember { mutableStateOf(false) }
    var specificAutotagTag by remember { mutableStateOf<String?>(null) }
    
    var filterQuery by remember { mutableStateOf("") }
    var barExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(barExpanded) { onSearchBarExpandedChange(barExpanded) }
    androidx.activity.compose.BackHandler(enabled = barExpanded) { barExpanded = false; filterQuery = "" }
    DisposableEffect(Unit) { onDispose { onSearchBarExpandedChange(false) } }
    val visibleTags = remember(uiState.tags, filterQuery) {
        if (filterQuery.isBlank()) uiState.tags
        else uiState.tags.filter { it.name.contains(filterQuery.trim(), ignoreCase = true) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Text(
                text = "Tag Catalog",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
            )
            if (uiState.tags.isEmpty() && !uiState.isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No tags in catalog. Add some or use images/videos.")
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 140.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visibleTags) { tagInfo ->
                        TagItem(
                            tagInfo = tagInfo,
                            onRename = { showRenameDialog = tagInfo },
                            onDelete = { showDeleteConfirm = tagInfo }
                        )
                    }
                }
            }
        }

        // Floating collapsible bar (botlery style)
        // Con la barra expandida, los indicadores de página van justo encima del input
        val pages = com.ojitos369.lumaloop.ui.components.LocalPageIndicator.current
        androidx.compose.animation.AnimatedVisibility(
            visible = barExpanded && pages != null && pages.count > 1,
            enter = androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 16.dp + 56.dp + 8.dp)
        ) {
            if (pages != null) {
                com.ojitos369.lumaloop.ui.components.PageIndicatorDots(
                    count = pages.count,
                    current = pages.current,
                    onMedia = true
                )
            }
        }
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 16.dp)
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (barExpanded) {
                    IconButton(onClick = { barExpanded = false; filterQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                    TextField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        placeholder = { Text("Filter tags") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        )
                    )
                } else {
                    IconButton(onClick = { barExpanded = true }) {
                        Icon(Icons.Default.Search, contentDescription = "Filter tags")
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "Add Tag", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { showAutotagConfirm = true }) {
                        Icon(Icons.Default.AutoFixHigh, contentDescription = "Autotag Now")
                    }
                    IconButton(onClick = { showSortMenu = true }) {
                        Icon(Icons.Default.Sort, contentDescription = "Sort")
                    }
                    IconButton(onClick = { showOptionsMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Options")
                    }
                }
            }
        }

        run {
            LoadingOverlay(
                isVisible = uiState.isAutoTagging,
                title = "Autotagging...",
                currentFileName = uiState.currentAutoTagItem,
                processedFiles = uiState.processedCount,
                totalFiles = uiState.totalCount,
                progress = if (uiState.totalCount > 0) uiState.processedCount.toFloat() / uiState.totalCount else 0f
            )
        }
    }

    if (showSortMenu) {
        ModalBottomSheet(onDismissRequest = { showSortMenu = false }, containerColor = MaterialTheme.colorScheme.background) {
            Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                Text("Sort", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(8.dp))
                listOf(
                    "Name (A-Z)" to TagSortOption.NAME_ASC,
                    "Name (Z-A)" to TagSortOption.NAME_DESC,
                    "Most Elements" to TagSortOption.COUNT_DESC,
                    "Least Elements" to TagSortOption.COUNT_ASC
                ).forEach { (label, option) ->
                    Text(
                        text = label,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { viewModel.setSortOption(option); showSortMenu = false }
                            .padding(16.dp)
                    )
                }
            }
        }
    }

    if (showOptionsMenu) {
        ModalBottomSheet(onDismissRequest = { showOptionsMenu = false }, containerColor = MaterialTheme.colorScheme.background) {
            Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                Text(
                    text = "Export Tags",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showOptionsMenu = false; exportLauncher.launch("tags_backup.json") }
                        .padding(16.dp)
                )
                Text(
                    text = "Import Tags",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showOptionsMenu = false; importLauncher.launch(arrayOf("application/json")) }
                        .padding(16.dp)
                )
            }
        }
    }
    
    // Dialogs
    if (showAddDialog) {
        var newTagName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add New Tag") },
            text = {
                TextField(
                    value = newTagName,
                    onValueChange = { newTagName = it },
                    placeholder = { Text("Tag name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (newTagName.isNotBlank()) {
                        val tags = newTagName.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                        tags.forEach { viewModel.addTag(it) }
                        specificAutotagTag = if (tags.size == 1) tags[0] else null
                    }
                    showAddDialog = false
                }) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )
    }
    
    showRenameDialog?.let { tag ->
        var newName by remember { mutableStateOf(tag.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = null },
            title = { Text("Rename Tag") },
            text = {
                TextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val trimmed = newName.trim()
                    if (trimmed.isNotBlank() && trimmed != tag.name) {
                        viewModel.renameTag(tag.name, trimmed)
                        specificAutotagTag = trimmed
                        showRenameDialog = null
                    } else {
                        showRenameDialog = null
                    }
                }) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = null }) { Text("Cancel") }
            }
        )
    }
    
    showDeleteConfirm?.let { tag ->
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = null },
            title = { Text("Delete Tag") },
            text = { Text("Are you sure you want to delete '${tag.name}'? This will remove the tag from all media items. The media items themselves will NOT be deleted.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteTag(tag.name)
                        showDeleteConfirm = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = null }) { Text("Cancel") }
            }
        )
    }
    
    if (showAutotagConfirm) {
        AlertDialog(
            onDismissRequest = { showAutotagConfirm = false },
            title = { Text("Run Autotag") },
            text = { Text("This will analyze all media names and automatically assign tags from your catalog. This may take some time depending on the number of items.") },
            confirmButton = {
                Button(onClick = {
                    viewModel.performAutoTag()
                    showAutotagConfirm = false
                }) { Text("Start") }
            },
            dismissButton = {
                TextButton(onClick = { showAutotagConfirm = false }) { Text("Cancel") }
            }
        )
    }

    specificAutotagTag?.let { tag ->
        AlertDialog(
            onDismissRequest = { specificAutotagTag = null },
            title = { Text("Run Autotag for '$tag'") },
            text = { Text("Do you want to run autotag for the tag '$tag' over all current elements? Elements whose names contain this tag will have it assigned automatically.") },
            confirmButton = {
                Button(onClick = {
                    viewModel.performAutoTag(targetTag = tag)
                    specificAutotagTag = null
                }) { Text("Run Now") }
            },
            dismissButton = {
                TextButton(onClick = { specificAutotagTag = null }) { Text("No, thanks") }
            }
        )
    }
}

@Composable
fun TagItem(
    tagInfo: TagInfo,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = {
            Text(
                text = tagInfo.name,
                fontWeight = FontWeight.Bold
            )
        },
        supportingContent = {
            Text(text = "${tagInfo.count} items associated")
        },
        trailingContent = {
            if (!tagInfo.isSystemTag) {
                Row {
                    IconButton(onClick = onRename) {
                        Icon(Icons.Default.Edit, contentDescription = "Rename", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    )
}
