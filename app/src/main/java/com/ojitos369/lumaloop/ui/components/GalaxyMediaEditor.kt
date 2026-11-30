package com.ojitos369.lumaloop.ui.components

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val GxBlue = Color(0xFF3E7BFA)
private val GxPill = Color(0xCC1E1E1E)
private val GxVeil = Color(0xAA000000)
private val GxGrid = Color(0x88FFFFFF)

private enum class GxTab { TRIM, TRANSFORM }
private enum class GxHandle { None, Move, TL, TR, BL, BR, L, R, T, B }

private val GxSpeeds = listOf(0.5f, 1f, 1.5f, 2f)
private const val GX_MIN_TRIM_MS = 500L

private fun fmtTime(ms: Long): String {
    val s = (ms.coerceAtLeast(0) / 1000).toInt()
    return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
}

private fun speedLabel(s: Float) = if (s == 1f) "1x" else "${s}x"

/** Reajusta el recorte (fracciones) al mayor rectángulo de relación [ratio] dentro del actual. */
private fun fitCropToRatio(p: GalaxyEditParams, ratio: Float?, displayRatio: Float): GalaxyEditParams {
    if (ratio == null || displayRatio <= 0f) return p
    val cw = (p.cropRight - p.cropLeft) * displayRatio
    val ch = p.cropBottom - p.cropTop
    if (cw <= 0f || ch <= 0f) return p
    val (w, h) = if (cw / ch > ratio) (ch * ratio) to ch else cw to (cw / ratio)
    val cx = (p.cropLeft + p.cropRight) / 2f
    val cy = (p.cropTop + p.cropBottom) / 2f
    val wf = w / displayRatio
    return p.copy(
        cropLeft = cx - wf / 2f, cropRight = cx + wf / 2f,
        cropTop = cy - h / 2f, cropBottom = cy + h / 2f
    )
}

private fun gxHit(r: Rect, o: Offset, tol: Float): GxHandle {
    val nl = kotlin.math.abs(o.x - r.left) <= tol
    val nr = kotlin.math.abs(o.x - r.right) <= tol
    val nt = kotlin.math.abs(o.y - r.top) <= tol
    val nb = kotlin.math.abs(o.y - r.bottom) <= tol
    val inX = o.x >= r.left - tol && o.x <= r.right + tol
    val inY = o.y >= r.top - tol && o.y <= r.bottom + tol
    return when {
        nl && nt -> GxHandle.TL
        nr && nt -> GxHandle.TR
        nl && nb -> GxHandle.BL
        nr && nb -> GxHandle.BR
        nl && inY -> GxHandle.L
        nr && inY -> GxHandle.R
        nt && inX -> GxHandle.T
        nb && inX -> GxHandle.B
        r.contains(o) -> GxHandle.Move
        else -> GxHandle.None
    }
}

/** Arrastra [h] del rectángulo [r] (px locales al marco fit fw x fh). [ratio] = ancho/alto en px o null. */
private fun gxDragCrop(
    h: GxHandle, r: Rect, dx: Float, dy: Float, fw: Float, fh: Float, ratio: Float?, minPx: Float
): Rect {
    if (h == GxHandle.None) return r
    if (h == GxHandle.Move) {
        val w = r.width
        val hh = r.height
        val l = (r.left + dx).coerceIn(0f, (fw - w).coerceAtLeast(0f))
        val t = (r.top + dy).coerceIn(0f, (fh - hh).coerceAtLeast(0f))
        return Rect(l, t, l + w, t + hh)
    }
    val left = h == GxHandle.TL || h == GxHandle.BL || h == GxHandle.L
    val right = h == GxHandle.TR || h == GxHandle.BR || h == GxHandle.R
    val top = h == GxHandle.TL || h == GxHandle.TR || h == GxHandle.T
    val bottom = h == GxHandle.BL || h == GxHandle.BR || h == GxHandle.B
    if (ratio == null) {
        var l = r.left; var t = r.top; var rr = r.right; var b = r.bottom
        if (left) l = (l + dx).coerceIn(0f, (rr - minPx).coerceAtLeast(0f))
        if (right) rr = (rr + dx).coerceIn((l + minPx).coerceAtMost(fw), fw)
        if (top) t = (t + dy).coerceIn(0f, (b - minPx).coerceAtLeast(0f))
        if (bottom) b = (b + dy).coerceIn((t + minPx).coerceAtMost(fh), fh)
        return Rect(l, t, rr, b)
    }
    val corner = (left || right) && (top || bottom)
    val sx = if (left) -1f else 1f
    val sy = if (top) -1f else 1f
    val ax = if (left) r.right else if (right) r.left else r.center.x
    val ay = if (top) r.bottom else if (bottom) r.top else r.center.y
    fun xr(w: Float) = if (sx > 0) Rect(ax, 0f, ax + w, 0f) else Rect(ax - w, 0f, ax, 0f)
    fun yr(hh: Float) = if (sy > 0) Rect(0f, ay, 0f, ay + hh) else Rect(0f, ay - hh, 0f, ay)
    if (corner) {
        val px = (if (left) r.left else r.right) + dx
        val py = (if (top) r.top else r.bottom) + dy
        val wC = kotlin.math.max(minPx, sx * (px - ax))
        val hC = kotlin.math.max(minPx, sy * (py - ay))
        var w = kotlin.math.max(wC, hC * ratio)
        val maxW = kotlin.math.min(if (sx > 0) fw - ax else ax, (if (sy > 0) fh - ay else ay) * ratio)
        w = w.coerceAtMost(maxW).coerceAtLeast(kotlin.math.min(minPx, maxW))
        val hh = w / ratio
        val xs = xr(w); val ys = yr(hh)
        return Rect(xs.left, ys.top, xs.right, ys.bottom)
    }
    if (left || right) {
        val px = (if (left) r.left else r.right) + dx
        var w = kotlin.math.max(minPx, sx * (px - ax))
        val cy = r.center.y
        val maxH = 2f * kotlin.math.min(cy, fh - cy)
        val maxW = kotlin.math.min(if (sx > 0) fw - ax else ax, maxH * ratio)
        w = w.coerceAtMost(maxW).coerceAtLeast(kotlin.math.min(minPx, maxW))
        val hh = w / ratio
        val xs = xr(w)
        return Rect(xs.left, cy - hh / 2f, xs.right, cy + hh / 2f)
    }
    val py = (if (top) r.top else r.bottom) + dy
    var hh = kotlin.math.max(minPx, sy * (py - ay))
    val cx = r.center.x
    val maxW = 2f * kotlin.math.min(cx, fw - cx)
    val maxH = kotlin.math.min(if (sy > 0) fh - ay else ay, maxW / ratio)
    hh = hh.coerceAtMost(maxH).coerceAtLeast(kotlin.math.min(minPx, maxH))
    val w = hh * ratio
    val ys = yr(hh)
    return Rect(cx - w / 2f, ys.top, cx + w / 2f, ys.bottom)
}

private class GxGesture { var base: GalaxyEditParams? = null }

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun GalaxyMediaEditor(
    activity: ComponentActivity,
    uri: Uri,
    isVideo: Boolean,
    isWatch: Boolean = false,
    onDismiss: () -> Unit,
    onExported: (exportedFile: File, saveAsCopy: Boolean) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current

    // ---- barras del sistema: iconos blancos ----
    DisposableEffect(Unit) {
        val c = WindowCompat.getInsetsController(activity.window, view)
        val prevS = c.isAppearanceLightStatusBars
        val prevN = c.isAppearanceLightNavigationBars
        c.isAppearanceLightStatusBars = false
        c.isAppearanceLightNavigationBars = false
        onDispose {
            c.isAppearanceLightStatusBars = prevS
            c.isAppearanceLightNavigationBars = prevN
        }
    }

    // ---- estado de edición + historial ----
    var params by remember { mutableStateOf(GalaxyEditParams()) }
    var undo by remember { mutableStateOf(listOf<GalaxyEditParams>()) }
    var redo by remember { mutableStateOf(listOf<GalaxyEditParams>()) }
    val gesture = remember { GxGesture() }

    fun commit(n: GalaxyEditParams) {
        if (n == params) return
        undo = undo + params
        redo = emptyList()
        params = n
    }
    fun beginGesture() { gesture.base = params }
    fun endGesture() {
        gesture.base?.let { if (it != params) { undo = undo + it; redo = emptyList() } }
        gesture.base = null
    }

    // ---- medio ----
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var durationMs by remember { mutableStateOf(0L) }
    var videoSize by remember { mutableStateOf(IntSize.Zero) }
    var isPlaying by remember { mutableStateOf(false) }
    var playPos by remember { mutableStateOf(0L) }
    var thumbs by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    var scrubbing by remember { mutableStateOf(false) }

    val player = remember(uri, isVideo) {
        if (!isVideo) null else ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            repeatMode = Player.REPEAT_MODE_OFF
            playWhenReady = false
            prepare()
        }
    }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY && durationMs == 0L) durationMs = player?.duration?.coerceAtLeast(0L) ?: 0L
            }
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) {
                    val w = (size.width * size.pixelWidthHeightRatio).toInt().coerceAtLeast(1)
                    videoSize = IntSize(w, size.height)
                }
            }
        }
        player?.addListener(l)
        onDispose {
            player?.removeListener(l)
            player?.release()
        }
    }

    LaunchedEffect(uri, isVideo) {
        if (!isVideo) bitmap = galaxyLoadOrientedBitmap(context, uri, 2048)
    }
    val initialParams = remember(durationMs) { GalaxyEditParams(trimEndMs = durationMs) }
    LaunchedEffect(durationMs) {
        if (durationMs > 0 && params.trimEndMs == 0L) params = params.copy(trimEndMs = durationMs)
    }
    LaunchedEffect(durationMs) {
        if (isVideo && durationMs > 0) thumbs = extractVideoThumbnails(context, uri, durationMs, 8)
    }

    // volumen / velocidad
    LaunchedEffect(player, params.muteAudio, params.speed) {
        player?.volume = if (params.muteAudio || isWatch) 0f else 1f
        player?.playbackParameters = PlaybackParameters(params.speed)
    }
    // bucle en trimStartMs..trimEndMs y posición
    LaunchedEffect(player, params.trimStartMs, params.trimEndMs, durationMs) {
        if (player == null) return@LaunchedEffect
        while (true) {
            delay(40)
            val start = params.trimStartMs
            val end = if (params.trimEndMs > start + 300) params.trimEndMs else durationMs
            if (!scrubbing) {
                val pos = player.currentPosition
                playPos = pos
                if (player.isPlaying && end > 0 && (pos >= end - 20 || pos < start - 80)) player.seekTo(start)
            }
        }
    }

    // ---- UI estado ----
    var tab by remember { mutableStateOf(if (isVideo) GxTab.TRIM else GxTab.TRANSFORM) }
    var aspectOpen by remember { mutableStateOf(!isVideo) }
    var menuOpen by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    var areaSize by remember { mutableStateOf(IntSize.Zero) }

    // ---- exportación ----
    var exporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableStateOf(-1f) }
    var videoJob by remember { mutableStateOf<GalaxyVideoExportJob?>(null) }
    var imageJob by remember { mutableStateOf<Job?>(null) }
    var cancelled by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { videoJob?.cancel(); imageJob?.cancel() } }

    fun fail(t: Throwable) {
        exporting = false
        if (!cancelled) Toast.makeText(context, "No se pudo exportar: ${t.message ?: "error"}", Toast.LENGTH_LONG).show()
    }
    fun doExport(asCopy: Boolean) {
        if (exporting) return
        player?.pause()
        cancelled = false
        exporting = true
        exportProgress = -1f
        if (isVideo) {
            val p = if (params.trimEndMs <= 0L) params.copy(trimEndMs = durationMs) else params
            try {
                videoJob = exportEditedVideo(
                    context, uri, p, isWatch,
                    onProgress = { exportProgress = it },
                    onDone = { f -> exporting = false; videoJob = null; onExported(f, asCopy) },
                    onError = { t -> videoJob = null; fail(t) }
                )
            } catch (t: Throwable) { fail(t) }
        } else {
            imageJob = scope.launch {
                try {
                    val f = exportEditedImage(context, uri, params)
                    exporting = false
                    onExported(f, asCopy)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) { fail(t) }
            }
        }
    }
    fun cancelExport() {
        cancelled = true
        videoJob?.cancel(); videoJob = null
        imageJob?.cancel(); imageJob = null
        exporting = false
    }

    BackHandler(enabled = exporting) { /* bloqueado mientras exporta */ }
    var confirmDiscard by remember { mutableStateOf(false) }
    BackHandler(enabled = !exporting) {
        if (params != initialParams) confirmDiscard = true else onDismiss()
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("¿Descartar cambios?") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onDismiss() }) { Text("Descartar") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Cancelar") } },
        )
    }

    // ---- geometría ----
    val rot = ((params.rotationDegrees % 360) + 360) % 360
    val baseRatio: Float = if (isVideo) {
        if (videoSize.height > 0) videoSize.width.toFloat() / videoSize.height else 16f / 9f
    } else bitmap?.let { it.width.toFloat() / it.height } ?: 1f
    val displayRatio = if (rot % 180 == 0) baseRatio else 1f / baseRatio
    val dm = activity.resources.displayMetrics
    val aspectValue = galaxyAspectRatioOf(params.aspectRatioId, dm.widthPixels, dm.heightPixels, displayRatio)

    val showCropFrame = !isVideo || tab == GxTab.TRANSFORM
    val showPill = !isVideo || tab == GxTab.TRANSFORM
    val showTimeline = isVideo && tab == GxTab.TRIM

    Box(Modifier.fillMaxSize().background(Color(0xFF000000))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // ===== barra superior =====
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { if (!exporting) onDismiss() }) {
                    Icon(Icons.Filled.Close, "Cerrar", tint = Color.White)
                }
                Box(Modifier.weight(1f))
                IconButton(
                    enabled = undo.isNotEmpty(),
                    onClick = { redo = redo + params; params = undo.last(); undo = undo.dropLast(1) }
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, "Deshacer", tint = if (undo.isNotEmpty()) Color.White else Color(0x55FFFFFF))
                }
                IconButton(
                    enabled = redo.isNotEmpty(),
                    onClick = { undo = undo + params; params = redo.last(); redo = redo.dropLast(1) }
                ) {
                    Icon(Icons.AutoMirrored.Filled.Redo, "Rehacer", tint = if (redo.isNotEmpty()) Color.White else Color(0x55FFFFFF))
                }
                IconButton(onClick = { commit(initialParams) }) {
                    Icon(Icons.Filled.Restore, "Revertir", tint = Color.White)
                }
                Box(
                    Modifier.padding(horizontal = 4.dp).clip(RoundedCornerShape(18.dp)).background(GxBlue)
                        .clickable { doExport(false) }.padding(horizontal = 16.dp, vertical = 8.dp)
                ) { Text("Guardar", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, "Más", tint = Color.White)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Guardar como copia") },
                            onClick = { menuOpen = false; doExport(true) }
                        )
                    }
                }
            }

            // ===== área central =====
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Box(
                    Modifier.fillMaxSize()
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = if (showPill) 64.dp else 8.dp)
                        .onSizeChanged { areaSize = it }
                ) {
                    val aw = areaSize.width.toFloat()
                    val ah = areaSize.height.toFloat()
                    if (aw > 0f && ah > 0f) {
                        val fw: Float; val fh: Float
                        if (aw / ah > displayRatio) { fh = ah; fw = fh * displayRatio } else { fw = aw; fh = fw / displayRatio }
                        val ox = (aw - fw) / 2f
                        val oy = (ah - fh) / 2f
                        val swap = rot % 180 != 0
                        val cw = if (swap) fh else fw
                        val ch = if (swap) fw else fh

                        // contenido rotado / espejado en vivo
                        Box(
                            Modifier.align(Alignment.Center)
                                .size(with(density) { cw.toDp() }, with(density) { ch.toDp() })
                                .graphicsLayer {
                                    rotationZ = rot.toFloat()
                                    scaleX = if (params.flipHorizontal) -1f else 1f
                                }
                        ) {
                            if (isVideo) {
                                val exo = player
                                AndroidView(
                                    modifier = Modifier.fillMaxSize(),
                                    // TextureView: respeta graphicsLayer (rotación/espejo); SurfaceView no.
                                    factory = { ctx ->
                                        android.view.TextureView(ctx).also { exo?.setVideoTextureView(it) }
                                    },
                                    update = { exo?.setVideoTextureView(it) }
                                )
                            } else {
                                bitmap?.let {
                                    Image(
                                        it.asImageBitmap(), null,
                                        Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds
                                    )
                                }
                            }
                        }

                        // marco de recorte interactivo
                        if (showCropFrame) {
                            val curParams by rememberUpdatedState(params)
                            val curRatio by rememberUpdatedState(aspectValue)
                            val tolPx = with(density) { 32.dp.toPx() }
                            val minPx = with(density) { 48.dp.toPx() }
                            var handle by remember { mutableStateOf(GxHandle.None) }
                            Canvas(
                                Modifier.fillMaxSize().systemGestureExclusion().pointerInput(fw, fh, ox, oy) {
                                    awaitEachGesture {
                                        // hit-test en el down (detectDragGestures da la posición tras el slop)
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val p0 = curParams
                                        val r0 = Rect(
                                            ox + p0.cropLeft * fw, oy + p0.cropTop * fh,
                                            ox + p0.cropRight * fw, oy + p0.cropBottom * fh
                                        )
                                        handle = gxHit(r0, down.position, tolPx)
                                        if (handle == GxHandle.None) return@awaitEachGesture
                                        down.consume()
                                        beginGesture()
                                        drag(down.id) { change ->
                                            val d = change.positionChange()
                                            change.consume()
                                            val p = curParams
                                            val r = Rect(
                                                p.cropLeft * fw, p.cropTop * fh,
                                                p.cropRight * fw, p.cropBottom * fh
                                            )
                                            val n = gxDragCrop(handle, r, d.x, d.y, fw, fh, curRatio, minPx)
                                            params = p.copy(
                                                cropLeft = n.left / fw, cropTop = n.top / fh,
                                                cropRight = n.right / fw, cropBottom = n.bottom / fh
                                            )
                                        }
                                        handle = GxHandle.None
                                        endGesture()
                                    }
                                }
                            ) {
                                val p = params
                                val l = ox + p.cropLeft * fw
                                val t = oy + p.cropTop * fh
                                val r = ox + p.cropRight * fw
                                val b = oy + p.cropBottom * fh
                                // velo
                                drawRect(GxVeil, Offset(ox, oy), Size(fw, t - oy))
                                drawRect(GxVeil, Offset(ox, b), Size(fw, oy + fh - b))
                                drawRect(GxVeil, Offset(ox, t), Size(l - ox, b - t))
                                drawRect(GxVeil, Offset(r, t), Size(ox + fw - r, b - t))
                                // cuadrícula 3x3
                                val gw = 1.dp.toPx()
                                for (i in 1..2) {
                                    val x = l + (r - l) * i / 3f
                                    val y = t + (b - t) * i / 3f
                                    drawLine(GxGrid, Offset(x, t), Offset(x, b), gw)
                                    drawLine(GxGrid, Offset(l, y), Offset(r, y), gw)
                                }
                                // borde
                                drawRect(Color.White, Offset(l, t), Size(r - l, b - t), style = Stroke(1.dp.toPx()))
                                // esquinas en L (3dp x 20dp)
                                val th = 3.dp.toPx()
                                val ln = 20.dp.toPx()
                                fun corner(cx: Float, cy: Float, sx: Float, sy: Float) {
                                    drawLine(Color.White, Offset(cx - sx * th / 2f, cy), Offset(cx + sx * ln, cy), th)
                                    drawLine(Color.White, Offset(cx, cy - sy * th / 2f), Offset(cx, cy + sy * ln), th)
                                }
                                corner(l, t, 1f, 1f); corner(r, t, -1f, 1f)
                                corner(l, b, 1f, -1f); corner(r, b, -1f, -1f)
                                // tiradores en lados
                                val hl = 24.dp.toPx() / 2f
                                val mx = (l + r) / 2f
                                val my = (t + b) / 2f
                                drawLine(Color.White, Offset(mx - hl, t), Offset(mx + hl, t), th)
                                drawLine(Color.White, Offset(mx - hl, b), Offset(mx + hl, b), th)
                                drawLine(Color.White, Offset(l, my - hl), Offset(l, my + hl), th)
                                drawLine(Color.White, Offset(r, my - hl), Offset(r, my + hl), th)
                            }
                        }
                    }
                }

                // píldora flotante
                if (showPill) {
                    Row(
                        Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp)
                            .clip(RoundedCornerShape(24.dp)).background(GxPill)
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GxPillItem(Icons.Filled.Flip, "Espejo", params.flipHorizontal) {
                            commit(
                                params.copy(
                                    flipHorizontal = !params.flipHorizontal,
                                    cropLeft = 1f - params.cropRight, cropRight = 1f - params.cropLeft
                                )
                            )
                        }
                        GxPillItem(Icons.Filled.Rotate90DegreesCw, "Rotar 90°", false) {
                            val nrot = (rot + 90) % 360
                            val nBase = if (nrot % 180 == 0) baseRatio else 1f / baseRatio
                            val full = params.copy(
                                rotationDegrees = nrot,
                                cropLeft = 0f, cropTop = 0f, cropRight = 1f, cropBottom = 1f
                            )
                            val nAspect = galaxyAspectRatioOf(params.aspectRatioId, dm.widthPixels, dm.heightPixels, nBase)
                            commit(fitCropToRatio(full, nAspect, nBase))
                        }
                        GxPillItem(Icons.Filled.AspectRatio, "Aspecto", aspectOpen) { aspectOpen = !aspectOpen }
                    }
                }
            }

            // ===== controles de video / timeline =====
            if (showTimeline) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    val start = params.trimStartMs
                    val end = if (params.trimEndMs > start + 300) params.trimEndMs else durationMs
                    Row(
                        Modifier.clip(RoundedCornerShape(24.dp)).background(GxPill)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = {
                            player?.let { pl ->
                                if (pl.isPlaying) pl.pause() else {
                                    if (pl.currentPosition >= end - 50 || pl.currentPosition < start) pl.seekTo(start)
                                    pl.play()
                                }
                            }
                        }) {
                            Icon(
                                if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                if (isPlaying) "Pausa" else "Reproducir", tint = Color.White
                            )
                        }
                        Text(
                            "${fmtTime(playPos - start)} / ${fmtTime(end - start)}",
                            color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(end = 12.dp)
                        )
                    }
                    Box(Modifier.width(12.dp))
                    Box {
                        Box(
                            Modifier.clip(RoundedCornerShape(18.dp))
                                .background(if (params.speed != 1f) GxBlue else GxPill)
                                .clickable { speedMenu = true }.padding(horizontal = 14.dp, vertical = 9.dp)
                        ) { Text(speedLabel(params.speed), color = Color.White, fontSize = 13.sp) }
                        DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                            GxSpeeds.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(speedLabel(s)) },
                                    onClick = { speedMenu = false; commit(params.copy(speed = s)) }
                                )
                            }
                        }
                    }
                }

                // timeline filmstrip
                var tlW by remember { mutableStateOf(0f) }
                val curParams by rememberUpdatedState(params)
                val curDur by rememberUpdatedState(durationMs)
                val curPos by rememberUpdatedState(playPos)
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 6.dp).systemGestureExclusion().height(56.dp)
                        .clip(RoundedCornerShape(6.dp)).background(Color(0xFF222222))
                        .onSizeChanged { tlW = it.width.toFloat() }
                        .pointerInput(Unit) {
                            var target = 0 // 1 inicio, 2 fin, 3 playhead
                            val tol = 28.dp.toPx()
                            val hw = 14.dp.toPx()
                            detectDragGestures(
                                onDragStart = { o ->
                                    val dur = curDur
                                    val p = curParams
                                    if (dur <= 0 || tlW <= 0f) { target = 0; return@detectDragGestures }
                                    val e = if (p.trimEndMs > p.trimStartMs + 300) p.trimEndMs else dur
                                    val sx = p.trimStartMs.toFloat() / dur * tlW + hw / 2f
                                    val ex = e.toFloat() / dur * tlW - hw / 2f
                                    val ds = kotlin.math.abs(o.x - sx)
                                    val de = kotlin.math.abs(o.x - ex)
                                    target = when {
                                        ds <= tol && ds <= de -> 1
                                        de <= tol -> 2
                                        else -> 3
                                    }
                                    beginGesture()
                                    scrubbing = true
                                },
                                onDragEnd = { scrubbing = false; endGesture(); target = 0 },
                                onDragCancel = { scrubbing = false; endGesture(); target = 0 },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val dur = curDur
                                    if (dur <= 0 || tlW <= 0f) return@detectDragGestures
                                    val ms = (change.position.x / tlW * dur).toLong().coerceIn(0L, dur)
                                    val p = curParams
                                    val e = if (p.trimEndMs > p.trimStartMs + 300) p.trimEndMs else dur
                                    when (target) {
                                        1 -> {
                                            val ns = ms.coerceAtMost(e - GX_MIN_TRIM_MS).coerceAtLeast(0L)
                                            params = p.copy(trimStartMs = ns, trimEndMs = e)
                                            playPos = ns; player?.seekTo(ns)
                                        }
                                        2 -> {
                                            val ne = ms.coerceAtLeast(p.trimStartMs + GX_MIN_TRIM_MS).coerceAtMost(dur)
                                            params = p.copy(trimEndMs = ne)
                                            playPos = ne; player?.seekTo(ne)
                                        }
                                        3 -> { playPos = ms; player?.seekTo(ms) }
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTapGestures { o ->
                                val dur = curDur
                                if (dur > 0 && tlW > 0f) {
                                    val ms = (o.x / tlW * dur).toLong().coerceIn(0L, dur)
                                    playPos = ms; player?.seekTo(ms)
                                }
                            }
                        }
                ) {
                    Row(Modifier.fillMaxSize()) {
                        thumbs.forEach {
                            Image(it, null, Modifier.weight(1f).fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                    }
                    Canvas(Modifier.fillMaxSize()) {
                        val dur = durationMs
                        if (dur <= 0) return@Canvas
                        val w = size.width; val h = size.height
                        val p = params
                        val e = if (p.trimEndMs > p.trimStartMs + 300) p.trimEndMs else dur
                        val sx = p.trimStartMs.toFloat() / dur * w
                        val ex = e.toFloat() / dur * w
                        drawRect(GxVeil, Offset(0f, 0f), Size(sx, h))
                        drawRect(GxVeil, Offset(ex, 0f), Size(w - ex, h))
                        val hw = 14.dp.toPx()
                        val st = 3.dp.toPx()
                        drawRect(Color.White, Offset(sx, st / 2f), Size(ex - sx, h - st), style = Stroke(st))
                        drawRect(Color.White, Offset(sx, 0f), Size(hw, h))
                        drawRect(Color.White, Offset(ex - hw, 0f), Size(hw, h))
                        val gr = Color(0xFF555555)
                        drawLine(gr, Offset(sx + hw / 2f, h * 0.3f), Offset(sx + hw / 2f, h * 0.7f), 2.dp.toPx())
                        drawLine(gr, Offset(ex - hw / 2f, h * 0.3f), Offset(ex - hw / 2f, h * 0.7f), 2.dp.toPx())
                        val px = (playPos.toFloat() / dur * w).coerceIn(0f, w)
                        drawLine(Color.White, Offset(px, 0f), Offset(px, h), 2.dp.toPx())
                        drawCircle(Color.White, 5.dp.toPx(), Offset(px, 4.dp.toPx()))
                    }
                }
            }

            // ===== chips de aspecto =====
            if (showPill && aspectOpen) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(Modifier.width(8.dp))
                    GalaxyAspectOptions.forEach { (id, label) ->
                        val sel = params.aspectRatioId == id
                        Box(
                            Modifier.clip(RoundedCornerShape(16.dp))
                                .background(if (sel) GxBlue else Color(0xFF2A2A2A))
                                .clickable {
                                    val nr = galaxyAspectRatioOf(id, dm.widthPixels, dm.heightPixels, displayRatio)
                                    commit(fitCropToRatio(params.copy(aspectRatioId = id), nr, displayRatio))
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) { Text(label, color = Color.White, fontSize = 13.sp) }
                    }
                    Box(Modifier.width(8.dp))
                }
            }

            // ===== barra inferior =====
            Row(
                Modifier.fillMaxWidth().height(64.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isVideo) {
                    GxBottomItem(Icons.Filled.ContentCut, "Recortar", tab == GxTab.TRIM) { tab = GxTab.TRIM }
                    GxBottomItem(Icons.Filled.Crop, "Transformar", tab == GxTab.TRANSFORM) { tab = GxTab.TRANSFORM }
                    val muted = params.muteAudio || isWatch
                    GxBottomItem(
                        if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp, "Audio", muted
                    ) { if (!isWatch) commit(params.copy(muteAudio = !params.muteAudio)) }
                } else {
                    GxBottomItem(Icons.Filled.Crop, "Transformar", true) { aspectOpen = !aspectOpen }
                }
            }
        }

        // ===== overlay de exportación =====
        if (exporting) {
            Box(
                Modifier.fillMaxSize().background(Color(0xCC000000))
                    .pointerInput(Unit) { detectTapGestures { } },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Exportando…", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Box(Modifier.height(16.dp))
                    if (exportProgress >= 0f) {
                        Box(Modifier.width(220.dp).height(6.dp).clip(CircleShape).background(Color(0x33FFFFFF))) {
                            Box(Modifier.fillMaxWidth(exportProgress.coerceIn(0.02f, 1f)).fillMaxSize().background(GxBlue))
                        }
                        Box(Modifier.height(8.dp))
                        Text("${(exportProgress * 100).toInt()}%", color = Color.White, fontSize = 13.sp)
                    } else {
                        Text("Procesando", color = Color(0xCCFFFFFF), fontSize = 13.sp)
                    }
                    Box(Modifier.height(20.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFF333333))
                            .clickable { cancelExport() }.padding(horizontal = 24.dp, vertical = 10.dp)
                    ) { Text("Cancelar", color = Color.White, fontSize = 14.sp) }
                }
            }
        }
    }
}

@Composable
private fun GxPillItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Row(
        Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, label, tint = if (active) GxBlue else Color.White, modifier = Modifier.size(20.dp))
        Box(Modifier.width(6.dp))
        Text(label, color = if (active) GxBlue else Color.White, fontSize = 13.sp)
    }
}

@Composable
private fun GxBottomItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val c = if (active) GxBlue else Color(0xFFCCCCCC)
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label, tint = c, modifier = Modifier.size(24.dp))
        Text(label, color = c, fontSize = 12.sp)
    }
}
