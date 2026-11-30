package com.ojitos369.lumaloop.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

object BotleryControlMetrics {
    val Button = 40.dp
    val TouchTarget = 48.dp
    val BarHeight = 52.dp
    val SelectionHeight = 52.dp
    val SelectionActionsHeight = 60.dp
    val ButtonColor = Color(0xE6002638)
    const val ScrollHideDelayMs = 900L
}

@Composable
fun reducedAnimations(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

@Composable
fun Modifier.notifyTouches(onTouch: () -> Unit): Modifier {
    val density = LocalDensity.current
    val latest by rememberUpdatedState(onTouch)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slop = viewConfiguration.touchSlop
            var maxDistance = 0f
            var notified = false
            fun notifyOnce() { if (!notified) { notified = true; latest() } }
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val point = event.changes.firstOrNull { it.id == down.id }
                if (event.changes.count { it.pressed } > 1) notifyOnce()
                if (point != null) {
                    maxDistance = maxOf(maxDistance, (point.position - down.position).getDistance())
                    if (maxDistance > slop) notifyOnce()
                }
                if (event.changes.none { it.pressed }) {
                    if (maxDistance <= slop) notifyOnce()
                    break
                }
            }
        }
    }
}

private object ScrollToTopRegistry {
    val visible = MutableStateFlow(false)
    var owner: Any? = null
    var action: (() -> Unit)? = null
}

@Composable
fun registerGridScrollToTop(gridState: LazyGridState) {
    val scope = rememberCoroutineScope()
    val owner = remember { Any() }
    val reduced = reducedAnimations()
    fun clear() {
        if (ScrollToTopRegistry.owner === owner) {
            ScrollToTopRegistry.visible.value = false
            ScrollToTopRegistry.owner = null
            ScrollToTopRegistry.action = null
        }
    }
    LaunchedEffect(gridState) {
        snapshotFlow {
            val page = gridState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
            Triple(gridState.isScrollInProgress, gridState.firstVisibleItemIndex > page, page)
        }.collectLatest { (moving, far, page) ->
            when {
                !far -> clear()
                moving -> {
                    ScrollToTopRegistry.owner = owner
                    ScrollToTopRegistry.action = {
                        scope.launch {
                            if (gridState.firstVisibleItemIndex > page * 3) gridState.scrollToItem(page * 2)
                            if (reduced) gridState.scrollToItem(0) else gridState.animateScrollToItem(0)
                            clear()
                        }
                    }
                    ScrollToTopRegistry.visible.value = true
                }
                else -> { delay(BotleryControlMetrics.ScrollHideDelayMs); clear() }
            }
        }
    }
    DisposableEffect(owner) { onDispose { clear() } }
}

data class BotleryActionItem(val icon: ImageVector, val label: String, val onClick: () -> Unit)

@Composable
fun BotleryCollapsibleBar(
    expanded: Boolean,
    onExpand: () -> Unit,
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Buscar o filtrar",
    menuActions: List<BotleryActionItem> = emptyList(),
    quickAction: BotleryActionItem? = null,
    activeFilter: String = "",
    onSubmit: () -> Unit = {},
) {
    val reduced = reducedAnimations()
    val scrolling by ScrollToTopRegistry.visible.collectAsState()
    val toTop = scrolling && !expanded
    var menu by remember { mutableStateOf(false) }
    val progress by androidx.compose.animation.core.animateFloatAsState(
        if (expanded) 1f else 0f, tween(if (reduced) 0 else 260), label = "botlery-bar",
    )
    BoxWithConstraints(modifier.fillMaxWidth().height(BotleryControlMetrics.BarHeight), contentAlignment = Alignment.Center) {
        val fullWidth = maxWidth
        Surface(
            modifier = Modifier.width(androidx.compose.ui.unit.lerp(BotleryControlMetrics.Button, fullWidth, progress))
                .height(androidx.compose.ui.unit.lerp(BotleryControlMetrics.Button, BotleryControlMetrics.BarHeight, progress)),
            shape = CircleShape,
            color = androidx.compose.ui.graphics.lerp(BotleryControlMetrics.ButtonColor, MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .96f), progress),
            shadowElevation = 5.dp * progress,
        ) {
            Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (expanded) {
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.Add, "Acciones") }
                        DropdownMenu(menu, { menu = false }) {
                            menuActions.forEach { item -> DropdownMenuItem(
                                text = { Text(item.label) }, leadingIcon = { Icon(item.icon, null) },
                                onClick = { menu = false; item.onClick() },
                            ) }
                        }
                    }
                    Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextField(
                        value = text, onValueChange = onTextChange, placeholder = { Text(placeholder) },
                        modifier = Modifier.weight(1f), singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                    if (text.isNotEmpty()) IconButton(onClick = { onTextChange("") }) { Icon(Icons.Filled.Clear, "Limpiar") }
                    quickAction?.let { IconButton(onClick = it.onClick) { Icon(it.icon, it.label) } }
                    TextButton(onClick = onSubmit) { Text("Ir") }
                } else {
                    Box(Modifier.fillMaxSize().clickable(role = Role.Button) {
                        if (toTop) ScrollToTopRegistry.action?.invoke() else onExpand()
                    }.semantics { contentDescription = if (toTop) "Ir al principio" else "Abrir búsqueda" }, contentAlignment = Alignment.Center) {
                        Icon(if (toTop) Icons.Filled.ArrowUpward else Icons.Filled.MoreVert, null, tint = Color.White)
                    }
                }
            }
        }
        if (!expanded && activeFilter.isNotBlank()) {
            Row(Modifier.align(Alignment.CenterEnd).padding(end = 10.dp).height(32.dp)
                .clip(CircleShape).background(BotleryControlMetrics.ButtonColor)
                .clickable { onTextChange("") }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(activeFilter, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Filled.Close, "Quitar filtro", tint = Color.White, modifier = Modifier.padding(start = 4.dp).size(16.dp))
            }
        }
    }
}

@Composable
fun BotlerySelectionTopBar(
    visible: Boolean, count: Int, allSelected: Boolean, onClose: () -> Unit,
    onToggleAll: () -> Unit, modifier: Modifier = Modifier,
) {
    AnimatedVisibility(visible, enter = fadeIn(tween(160)) + slideInVertically(tween(200)) { -it / 2 },
        exit = fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it / 2 }, modifier = modifier) {
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background.copy(alpha = .92f))
            .windowInsetsPadding(WindowInsets.statusBars).height(BotleryControlMetrics.SelectionHeight), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Salir de la selección") }
            Text(if (count == 1) "1 seleccionado" else "$count seleccionados", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onToggleAll) { Text(if (allSelected) "Ninguno" else "Todo") }
        }
    }
}

@Composable
fun BotlerySelectionActionBar(
    actions: List<BotleryActionItem>,
    overflowActions: List<Pair<String, () -> Unit>> = emptyList(),
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    Surface(modifier.fillMaxWidth().height(BotleryControlMetrics.SelectionActionsHeight), shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .96f), shadowElevation = 6.dp) {
        Row(Modifier.padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            val shown = actions.take(if (overflowActions.isEmpty()) 5 else 4)
            shown.forEach { item -> Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = item.onClick).padding(horizontal = 8.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(item.icon, item.label, modifier = Modifier.size(22.dp)); Text(item.label, fontSize = 10.sp, maxLines = 1)
            } }
            if (actions.size > shown.size || overflowActions.isNotEmpty()) Box {
                TextButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Más") }
                DropdownMenu(menu, { menu = false }) {
                    (actions.drop(shown.size).map { it.label to it.onClick } + overflowActions).forEach { (label, action) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; action() })
                    }
                }
            }
        }
    }
}

@Composable
fun BotleryBottomZone(
    selecting: Boolean, modifier: Modifier = Modifier,
    selection: @Composable () -> Unit, content: @Composable () -> Unit,
) {
    Box(modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).padding(horizontal = 12.dp, vertical = 8.dp)) {
        AnimatedContent(targetState = selecting, transitionSpec = {
            (fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 3 }) togetherWith
                (fadeOut(tween(120)) + slideOutVertically(tween(160)) { it / 3 })
        }, label = "botlery-bottom-zone") { if (it) selection() else content() }
    }
}
