@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.ojitos369.lumaloop.ui.components

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.ojitos369.lumaloop.ui.screens.MediaItem
import kotlinx.coroutines.launch
import androidx.media3.common.MediaItem as ExoMediaItem

private const val ENTER_MS = 240
private const val EXIT_MS = 200
private const val DISMISS_FRACTION = 0.18f

/**
 * Visor a pantalla completa (imagen zoomable + video Media3) con pager horizontal, cierre por
 * arrastre vertical, barras con degradado y transición animada desde [originBounds]
 * (coordenadas en la raíz de la ventana). Debe colocarse como overlay que ocupe toda la ventana.
 */
@Composable
fun BotleryMediaViewer(
    items: List<MediaItem>,
    initialUri: Uri,
    muteVideos: Boolean,
    isWatch: Boolean,
    originBounds: Rect? = null,
    onDismiss: () -> Unit,
    onEditTags: (MediaItem) -> Unit,
    onCropImage: (MediaItem) -> Unit,
    onEditWatchVideo: ((MediaItem) -> Unit)? = null,
    onDeleteItem: (MediaItem) -> Unit,
) {
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val scope = rememberCoroutineScope()
    val view = LocalView.current

    // Barras del sistema: iconos claros mientras el visor está abierto; se restaura al salir.
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        if (window == null) {
            onDispose { }
        } else {
            val controller = WindowCompat.getInsetsController(window, view)
            val prevStatus = controller.isAppearanceLightStatusBars
            val prevNav = controller.isAppearanceLightNavigationBars
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            onDispose {
                val c = WindowInsetsControllerCompat(window, view)
                c.isAppearanceLightStatusBars = prevStatus
                c.isAppearanceLightNavigationBars = prevNav
            }
        }
    }

    val startIndex = remember(initialUri) {
        items.indexOfFirst { it.uri == initialUri }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = startIndex) { items.size }
    val currentItem = items.getOrNull(pagerState.currentPage) ?: items.first()

    var zoomed by remember { mutableStateOf(false) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var barsVisible by remember { mutableStateOf(true) }
    var showDetails by remember { mutableStateOf(false) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var containerOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }

    // 0 = en la celda de origen, 1 = pantalla completa.
    val progress = remember { Animatable(if (originBounds != null) 0f else 0f) }
    var closing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(ENTER_MS, easing = FastOutSlowInEasing))
    }

    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            progress.animateTo(0f, tween(EXIT_MS, easing = FastOutSlowInEasing))
            onDismiss()
        }
    }

    BackHandler(enabled = !closing) { close() }

    LaunchedEffect(pagerState.currentPage) {
        zoomed = false
        dragY = 0f
    }

    val heightPx = containerSize.height.toFloat().coerceAtLeast(1f)
    val dragFraction = (dragY / heightPx).coerceIn(0f, 1f)
    val bgAlpha = progress.value * (1f - (dragFraction / DISMISS_FRACTION).coerceIn(0f, 1f) * 0.7f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                containerSize = it.size
                containerOrigin = it.positionInRoot()
            }
            .background(Color(0xFF000000).copy(alpha = bgAlpha.coerceIn(0f, 1f)))
    ) {
        // Contenido con transformación desde/hacia la celda.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = progress.value
                    if (originBounds != null && containerSize.width > 0 && containerSize.height > 0) {
                        val sx = originBounds.width / containerSize.width
                        val sy = originBounds.height / containerSize.height
                        val s = (sx + sy) / 2f
                        val ocx = originBounds.center.x - containerOrigin.x
                        val ocy = originBounds.center.y - containerOrigin.y
                        val dx = ocx - containerSize.width / 2f
                        val dy = ocy - containerSize.height / 2f
                        val scaleNow = s + (1f - s) * p
                        scaleX = scaleNow
                        scaleY = scaleNow
                        translationX = dx * (1f - p)
                        translationY = dy * (1f - p) + dragY
                    } else {
                        val scaleNow = 0.92f + 0.08f * p
                        scaleX = scaleNow
                        scaleY = scaleNow
                        translationY = dragY
                    }
                    alpha = p.coerceIn(0f, 1f)
                }
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                pageSpacing = 12.dp,
                beyondBoundsPageCount = 1,
                userScrollEnabled = !zoomed && dragY == 0f && !closing,
                key = { index -> items[index].uri.toString() }
            ) { page ->
                val item = items[page]
                val isCurrent = page == pagerState.currentPage
                if (item.isVideo) {
                    BotleryVideoPage(
                        item = item,
                        isCurrentPage = isCurrent,
                        muted = muteVideos,
                        onTap = { barsVisible = !barsVisible },
                        onDismissDrag = { dragY = it },
                        onDismissDragEnd = { y ->
                            if (y > heightPx * DISMISS_FRACTION) close() else dragY = 0f
                        }
                    )
                } else {
                    BotleryZoomableImage(
                        uri = item.uri,
                        onZoomChanged = { if (isCurrent) zoomed = it },
                        onTap = { barsVisible = !barsVisible },
                        onDismissDrag = { if (isCurrent) dragY = it },
                        onDismissDragEnd = { y ->
                            if (y > heightPx * DISMISS_FRACTION) close() else dragY = 0f
                        }
                    )
                }
            }
        }

        val showBars = barsVisible && dragY == 0f && !closing

        // Barra superior.
        AnimatedVisibility(
            visible = showBars,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { close() }) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Cerrar", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentItem.name,
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (currentItem.tags.isNotEmpty()) {
                        Text(
                            text = currentItem.tags.joinToString(" · ") { "#$it" },
                            color = Color.White.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Barra inferior con acciones.
        AnimatedVisibility(
            visible = showBars,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onEditTags(currentItem) }) {
                    Icon(Icons.Filled.Label, contentDescription = "Etiquetas", tint = Color.White)
                }
                if (!currentItem.isVideo) {
                    IconButton(onClick = { onCropImage(currentItem) }) {
                        Icon(Icons.Filled.Crop, contentDescription = "Recortar", tint = Color.White)
                    }
                }
                if (isWatch && currentItem.isVideo && onEditWatchVideo != null) {
                    IconButton(onClick = { onEditWatchVideo(currentItem) }) {
                        Icon(Icons.Filled.Watch, contentDescription = "Editar video reloj", tint = Color.White)
                    }
                }
                IconButton(onClick = { onDeleteItem(currentItem) }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Eliminar", tint = Color.White)
                }
                IconButton(onClick = { showDetails = true }) {
                    Icon(Icons.Filled.Info, contentDescription = "Detalles", tint = Color.White)
                }
            }
        }
    }

    if (showDetails) {
        AlertDialog(
            onDismissRequest = { showDetails = false },
            confirmButton = { TextButton(onClick = { showDetails = false }) { Text("Cerrar") } },
            title = { Text("Detalles") },
            text = {
                Column {
                    Text("Nombre: ${currentItem.name}")
                    Text("Tipo: ${if (currentItem.isVideo) "Video" else "Imagen"}")
                    Text("Modificado: ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(currentItem.lastModified))}")
                    Text("Etiquetas: ${if (currentItem.tags.isEmpty()) "ninguna" else currentItem.tags.joinToString(", ")}")
                    Text("URI: ${currentItem.uri}")
                }
            }
        )
    }
}

/** Página de video: ExoPlayer solo activo en la página actual; se libera al salir de ella. */
@Composable
private fun BotleryVideoPage(
    item: MediaItem,
    isCurrentPage: Boolean,
    muted: Boolean,
    onTap: () -> Unit,
    onDismissDrag: (Float) -> Unit,
    onDismissDragEnd: (Float) -> Unit,
) {
    val context = LocalContext.current
    var player by remember { mutableStateOf<ExoPlayer?>(null) }

    DisposableEffect(isCurrentPage, item.uri) {
        if (isCurrentPage) {
            val p = ExoPlayer.Builder(context).build().apply {
                setMediaItem(ExoMediaItem.fromUri(item.uri))
                repeatMode = Player.REPEAT_MODE_ONE
                prepare()
                playWhenReady = true
            }
            player = p
            onDispose {
                p.pause()
                p.release()
                if (player === p) player = null
            }
        } else {
            player = null
            onDispose { }
        }
    }

    LaunchedEffect(player, muted) {
        player?.volume = if (muted) 0f else 1f
    }

    var dy by remember { mutableFloatStateOf(0f) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInputDragDismiss(
                onDrag = { delta -> dy = (dy + delta).coerceAtLeast(0f); onDismissDrag(dy) },
                onEnd = { onDismissDragEnd(dy); dy = 0f }
            )
    ) {
        val p = player
        if (p != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = true
                        controllerShowTimeoutMs = 3000
                        setOnClickListener { onTap() }
                    }
                },
                update = { it.player = p },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

private fun Modifier.pointerInputDragDismiss(
    onDrag: (Float) -> Unit,
    onEnd: () -> Unit,
): Modifier = this.then(
    Modifier.pointerInputVertical(onDrag, onEnd)
)

private fun Modifier.pointerInputVertical(
    onDrag: (Float) -> Unit,
    onEnd: () -> Unit,
): Modifier = this.pointerInput(Unit) {
        detectVerticalDragGestures(
            onDragEnd = { onEnd() },
            onDragCancel = { onEnd() },
            onVerticalDrag = { change, amount ->
                change.consume()
                onDrag(amount)
            }
        )
    }
