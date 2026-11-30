package com.ojitos369.lumaloop.ui.components

import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.IntSize
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val MIN_SCALE = 1f
private const val MAX_SCALE = 5f
private const val DOUBLE_TAP_SCALE = 2.5f
private const val DOUBLE_TAP_MS = 280
private const val ELASTIC = 0.5f

/**
 * Imagen con zoom continuo (1x..5x), doble toque animado, pan con límites elásticos e inercia,
 * y arrastre vertical a 1x para cerrar el visor.
 *
 * @param onZoomChanged true cuando la escala > 1 (el pager debe bloquearse).
 * @param onTap toque simple (alterna barras).
 * @param onDismissDrag desplazamiento vertical acumulado (px, >= 0) mientras se arrastra a 1x.
 * @param onDismissDragEnd se suelta el arrastre vertical; recibe el desplazamiento final en px.
 */
@Composable
fun BotleryZoomableImage(
    uri: Uri,
    modifier: Modifier = Modifier,
    onZoomChanged: (Boolean) -> Unit = {},
    onTap: () -> Unit = {},
    onDismissDrag: (Float) -> Unit = {},
    onDismissDragEnd: (Float) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val viewConfig = LocalViewConfiguration.current
    val context = LocalContext.current

    var scale by remember { mutableFloatStateOf(1f) }
    var offX by remember { mutableFloatStateOf(0f) }
    var offY by remember { mutableFloatStateOf(0f) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var anim: Job? by remember { mutableStateOf(null) }

    val zoomCb by rememberUpdatedState(onZoomChanged)
    val tapCb by rememberUpdatedState(onTap)
    val dragCb by rememberUpdatedState(onDismissDrag)
    val dragEndCb by rememberUpdatedState(onDismissDragEnd)

    LaunchedEffect(uri) {
        scale = 1f; offX = 0f; offY = 0f
        zoomCb(false)
    }

    fun maxX(s: Float) = (size.width * (s - 1f) / 2f).coerceAtLeast(0f)
    fun maxY(s: Float) = (size.height * (s - 1f) / 2f).coerceAtLeast(0f)

    // Resistencia elástica fuera de límites.
    fun elastic(value: Float, delta: Float, max: Float): Float {
        val next = value + delta
        return if (abs(next) <= max) next
        else if (abs(value) >= max && (value * delta) > 0f) value + delta * ELASTIC
        else next
    }

    fun settle(vx: Float, vy: Float) {
        anim?.cancel()
        anim = scope.launch {
            val mx = maxX(scale)
            val my = maxY(scale)
            val jx = launch {
                if (abs(offX) > mx) {
                    animate(offX, offX.coerceIn(-mx, mx), animationSpec = spring()) { v, _ -> offX = v }
                } else if (abs(vx) > 50f && mx > 0f) {
                    animateDecay(offX, vx, androidx.compose.animation.core.FloatExponentialDecaySpec()) { v, _ ->
                        offX = v.coerceIn(-mx, mx)
                    }
                }
            }
            val jy = launch {
                if (abs(offY) > my) {
                    animate(offY, offY.coerceIn(-my, my), animationSpec = spring()) { v, _ -> offY = v }
                } else if (abs(vy) > 50f && my > 0f) {
                    animateDecay(offY, vy, androidx.compose.animation.core.FloatExponentialDecaySpec()) { v, _ ->
                        offY = v.coerceIn(-my, my)
                    }
                }
            }
            jx.join(); jy.join()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { tapCb() },
                    onDoubleTap = { tap ->
                        anim?.cancel()
                        val startScale = scale
                        val startX = offX
                        val startY = offY
                        val zoomIn = startScale < 1.5f
                        val target = if (zoomIn) DOUBLE_TAP_SCALE else 1f
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        // Punto tocado queda bajo el dedo: off = (c - tap) * (target-1) con escala base 1.
                        val tx = if (zoomIn) ((cx - tap.x) * (target - 1f)).coerceIn(-maxX(target), maxX(target)) else 0f
                        val ty = if (zoomIn) ((cy - tap.y) * (target - 1f)).coerceIn(-maxY(target), maxY(target)) else 0f
                        anim = scope.launch {
                            animate(
                                0f, 1f,
                                animationSpec = tween(DOUBLE_TAP_MS, easing = FastOutSlowInEasing)
                            ) { p, _ ->
                                scale = startScale + (target - startScale) * p
                                offX = startX + (tx - startX) * p
                                offY = startY + (ty - startY) * p
                                zoomCb(scale > 1.01f)
                            }
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    anim?.cancel()
                    val tracker = VelocityTracker()
                    var pastSlop = false
                    var mode = 0 // 0 indeciso, 1 transformar, 2 cierre vertical, 3 ignorar (pager)
                    var accX = 0f
                    var accY = 0f
                    var dismissY = 0f
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2 && mode != 3) {
                            mode = 1
                            if (dismissY != 0f) { dismissY = 0f; dragCb(0f) }
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = false)
                            if (zoom != 1f || pan != Offset.Zero) {
                                val newScale = (scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
                                val ratio = newScale / scale
                                val c = Offset(centroid.x - size.width / 2f, centroid.y - size.height / 2f)
                                offX = elastic(offX * ratio + c.x * (1f - ratio), pan.x, maxX(newScale)) - 0f
                                offY = elastic(offY * ratio + c.y * (1f - ratio), pan.y, maxY(newScale))
                                scale = newScale
                                zoomCb(scale > 1.01f)
                            }
                            event.changes.forEach { it.consume() }
                        } else if (pressed == 1) {
                            val change = event.changes.firstOrNull { it.pressed } ?: continue
                            val delta = change.positionChange()
                            tracker.addPointerInputChange(change)
                            if (!pastSlop) {
                                accX += delta.x
                                accY += delta.y
                                if (abs(accX) > viewConfig.touchSlop || abs(accY) > viewConfig.touchSlop) {
                                    pastSlop = true
                                    mode = when {
                                        scale > 1.01f -> 1
                                        abs(accY) > abs(accX) && accY > 0f -> 2
                                        else -> 3
                                    }
                                }
                            } else if (mode == 1) {
                                offX = elastic(offX, delta.x, maxX(scale))
                                offY = elastic(offY, delta.y, maxY(scale))
                                change.consume()
                            } else if (mode == 2) {
                                dismissY = (dismissY + delta.y).coerceAtLeast(0f)
                                dragCb(dismissY)
                                change.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    when (mode) {
                        2 -> dragEndCb(dismissY)
                        1 -> {
                            if (scale < 1.02f) {
                                scale = 1f
                                zoomCb(false)
                            }
                            val v = tracker.calculateVelocity()
                            settle(v.x, v.y)
                        }
                    }
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offX
                translationY = offY
            }
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(uri)
                .size(2400, 2400)
                .crossfade(true)
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )
    }
}
