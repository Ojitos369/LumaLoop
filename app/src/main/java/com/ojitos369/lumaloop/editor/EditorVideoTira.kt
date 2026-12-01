package com.ojitos369.lumaloop.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import com.ojitos369.lumaloop.editor.CalculoEditorVideo as Calc

private enum class ArrastreTiraGalaxy { TIRA, CABEZAL, INICIO, FIN }

private val AnchoAsa = 14.dp
private val AltoTiraGalaxy = 44.dp
private val SobraCabezal = 5.dp
private val AnchoMiniaturaGalaxy = 36.dp

/**
 * Tira de Recortar como la galería: miniaturas con esquinas redondeadas, asas blancas en inicio y fin, lo recortado
 * atenuado y cabezal blanco que recorre la tira. Agregado pedido: pellizco horizontal = zoom (1x a 20x, centrado en el
 * foco); con zoom un dedo desplaza la tira; dos dedos arrastrados mueven el cabezal. Sin zoom, un dedo busca.
 *
 * Las miniaturas se piden en `Dispatchers.IO` ([MiniaturasEditorVideo.obtener]); en el hilo principal solo se consulta
 * la caché. Una capa base (densidad del zoom 1, ya cargada) queda debajo mientras llegan las de la densidad del zoom.
 */
@Composable
internal fun TiraRecorteGalaxy(
    miniaturas: MiniaturasEditorVideo,
    edicion: EdicionVideo,
    fps: Float,
    vista: VistaTira,
    cabezalMs: () -> Long,
    alVista: (VistaTira) -> Unit,
    alBuscar: (ms: Long, final: Boolean) -> Unit,
    alMoverAsa: (esInicio: Boolean, ms: Long) -> Unit,
    alSoltarAsa: (esInicio: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val densidad = LocalDensity.current
    val asaPx = with(densidad) { AnchoAsa.toPx() }
    val altoPx = with(densidad) { AltoTiraGalaxy.roundToPx() }
    val anchoMiniPx = with(densidad) { AnchoMiniaturaGalaxy.toPx() }
    val toquePx = with(densidad) { 22.dp.toPx() }
    var total by remember { mutableFloatStateOf(0f) }
    val ancho = (total - 2 * asaPx).coerceAtLeast(1f)
    val dur = edicion.duracionMs

    val e by rememberUpdatedState(edicion)
    val v by rememberUpdatedState(vista)
    val anchoActual by rememberUpdatedState(ancho)
    val cambiarVista by rememberUpdatedState(alVista)
    val buscar by rememberUpdatedState(alBuscar)
    val moverAsa by rememberUpdatedState(alMoverAsa)
    val soltarAsa by rememberUpdatedState(alSoltarAsa)

    Box(
        modifier
            .fillMaxWidth()
            .height(AltoTiraGalaxy + SobraCabezal * 2)
            .onSizeChanged { total = it.width.toFloat() }
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val abajo = awaitFirstDown(requireUnconsumed = false)
                    val w = anchoActual
                    val d = e.duracionMs
                    fun xDe(ms: Double) = asaPx + TiraVideo.msAX(ms, v, d, w)
                    fun msDe(x: Float) = TiraVideo.xAMs(x - asaPx, v, d, w).toLong().coerceIn(0L, d)
                    val px = abajo.position.x
                    val xI = xDe(e.inicioMs.toDouble())
                    val xF = xDe(e.finMs.toDouble())
                    val xC = xDe(cabezalMs().toDouble())
                    val dI = abs(px - (xI - asaPx / 2f))
                    val dF = abs(px - (xF + asaPx / 2f))
                    val modo = when {
                        dI <= toquePx && dI <= dF -> ArrastreTiraGalaxy.INICIO
                        dF <= toquePx -> ArrastreTiraGalaxy.FIN
                        abs(px - xC) <= toquePx * 0.8f -> ArrastreTiraGalaxy.CABEZAL
                        else -> ArrastreTiraGalaxy.TIRA
                    }
                    // Al tomar un asa se conserva la distancia al borde para que no salte.
                    val desfase = when (modo) {
                        ArrastreTiraGalaxy.INICIO -> px - xI
                        ArrastreTiraGalaxy.FIN -> px - xF
                        else -> 0f
                    }
                    abajo.consume()
                    var recorrido = 0f
                    var movido = false
                    var dosDedos = false
                    var ultimaX = px
                    while (true) {
                        val ev = awaitPointerEvent()
                        val presionados = ev.changes.filter { it.pressed }
                        if (presionados.isEmpty()) break
                        if (presionados.size >= 2 && (modo == ArrastreTiraGalaxy.TIRA || modo == ArrastreTiraGalaxy.CABEZAL)) {
                            dosDedos = true
                            val zoom = ev.calculateZoom()
                            val foco = ev.calculateCentroid(useCurrent = true).x - asaPx
                            if (zoom != 1f && zoom.isFinite()) cambiarVista(TiraVideo.zoomEnFoco(v, zoom, foco, e.duracionMs, anchoActual))
                            val pan = ev.calculatePan().x
                            if (pan != 0f) {
                                val ms = cabezalMs() + pan * TiraVideo.msPorPx(e.duracionMs, anchoActual, v.zoom)
                                buscar(ms.toLong().coerceIn(0L, e.duracionMs), false)
                            }
                        } else if (!dosDedos) {
                            val c = presionados.first()
                            ultimaX = c.position.x
                            when (modo) {
                                ArrastreTiraGalaxy.INICIO -> moverAsa(true, msDe(c.position.x - desfase))
                                ArrastreTiraGalaxy.FIN -> moverAsa(false, msDe(c.position.x - desfase))
                                ArrastreTiraGalaxy.CABEZAL -> buscar(msDe(c.position.x), false)
                                ArrastreTiraGalaxy.TIRA -> {
                                    val dx = c.positionChange().x
                                    recorrido += abs(dx)
                                    if (recorrido > slop) movido = true
                                    if (movido) {
                                        if (v.zoom > 1.001f) cambiarVista(TiraVideo.desplazar(v, dx, e.duracionMs, anchoActual))
                                        else buscar(msDe(c.position.x), false)
                                    }
                                }
                            }
                        }
                        ev.changes.forEach { it.consume() }
                    }
                    when {
                        modo == ArrastreTiraGalaxy.INICIO -> soltarAsa(true)
                        modo == ArrastreTiraGalaxy.FIN -> soltarAsa(false)
                        modo == ArrastreTiraGalaxy.TIRA && !movido && !dosDedos -> buscar(msDe(ultimaX), true)
                        else -> buscar(cabezalMs(), true)
                    }
                }
            },
    ) {
        if (total <= 0f || dur <= 0) return@Box
        val zoom = vista.zoom
        val msPx = TiraVideo.msPorPx(dur, ancho, zoom)
        // Capa base: densidad del zoom 1 (pocas miniaturas, aproximadas y rápidas); se estira con el zoom.
        val durBase = Calc.duracionMiniatura(TiraVideo.msPorPx(dur, ancho, 1f), anchoMiniPx, fps)
        val durDetalle = Calc.duracionMiniatura(msPx, anchoMiniPx, fps)
        val conDetalle = zoom > 1.001f && durDetalle < durBase
        Box(
            Modifier
                .padding(horizontal = AnchoAsa, vertical = SobraCabezal)
                .fillMaxSize()
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF2A2A2A)),
        ) {
            CapaMiniaturas(miniaturas, vista, dur, ancho, durBase, exacto = false, altoPx = altoPx)
            if (conDetalle) CapaMiniaturas(miniaturas, vista, dur, ancho, durDetalle, exacto = durDetalle <= 1000.0, altoPx = altoPx)
        }
        Canvas(Modifier.fillMaxSize()) {
            val arriba = SobraCabezal.toPx()
            val abajo = size.height - arriba
            val izq = asaPx
            val der = size.width - asaPx
            fun x(ms: Double) = asaPx + TiraVideo.msAX(ms, vista, dur, ancho)
            val xI = x(edicion.inicioMs.toDouble())
            val xF = x(edicion.finMs.toDouble())
            val velo = Color(0xA6000000)
            if (xI > izq) drawRect(velo, Offset(izq, arriba), Size(minOf(xI, der) - izq, abajo - arriba))
            if (xF < der) drawRect(velo, Offset(maxOf(xF, izq), arriba), Size(der - maxOf(xF, izq), abajo - arriba))
            val borde = 2.dp.toPx()
            val bi = xI.coerceIn(izq, der)
            val bf = xF.coerceIn(izq, der)
            if (bf > bi) {
                drawRect(Color.White, Offset(bi, arriba), Size(bf - bi, borde))
                drawRect(Color.White, Offset(bi, abajo - borde), Size(bf - bi, borde))
            }
            val radio = CornerRadius(5.dp.toPx())
            val agarre = Color(0xFF3C3C3C)
            val alto = abajo - arriba
            if (xI >= izq - 0.5f && xI <= der + 0.5f) {
                drawRoundRect(Color.White, Offset(xI - asaPx, arriba), Size(asaPx, alto), radio)
                drawLine(agarre, Offset(xI - asaPx / 2f, arriba + alto * 0.35f), Offset(xI - asaPx / 2f, abajo - alto * 0.35f), 2.dp.toPx(), StrokeCap.Round)
            }
            if (xF >= izq - 0.5f && xF <= der + 0.5f) {
                drawRoundRect(Color.White, Offset(xF, arriba), Size(asaPx, alto), radio)
                drawLine(agarre, Offset(xF + asaPx / 2f, arriba + alto * 0.35f), Offset(xF + asaPx / 2f, abajo - alto * 0.35f), 2.dp.toPx(), StrokeCap.Round)
            }
            // Cabezal: se lee aquí (fase de dibujo) para no recomponer en cada cuadro de reproducción.
            val xC = x(cabezalMs().toDouble())
            if (xC in (izq - 1f)..(der + 1f)) {
                drawLine(Color.White, Offset(xC, 1.dp.toPx()), Offset(xC, size.height - 1.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

/** Miniaturas que cubren [durMini] ms cada una, solo las visibles; cada una se pide en su propia corrutina. */
@Composable
private fun CapaMiniaturas(
    miniaturas: MiniaturasEditorVideo,
    vista: VistaTira,
    duracionMs: Long,
    anchoPx: Float,
    durMini: Double,
    exacto: Boolean,
    altoPx: Int,
) {
    val densidad = LocalDensity.current
    val msPx = TiraVideo.msPorPx(duracionMs, anchoPx, vista.zoom)
    val visibles = Calc.miniaturasVisibles(vista.inicioMs.toLong(), msPx, anchoPx, 0f, durMini, duracionMs, margen = 1)
    val anchoDp = with(densidad) { (durMini / msPx).toFloat().toDp() }
    visibles.forEach { t ->
        key(t, exacto) {
            val bmp by produceState(miniaturas.enCache(t, exacto)?.asImageBitmap(), t, exacto) {
                if (value == null || exacto) miniaturas.obtener(t, exacto, altoPx)?.let { value = it.asImageBitmap() }
            }
            bmp?.let { b ->
                Image(
                    bitmap = b,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .offset { IntOffset(TiraVideo.msAX(t.toDouble(), vista, duracionMs, anchoPx).roundToInt(), 0) }
                        .width(anchoDp + 0.5.dp)
                        .fillMaxHeight(),
                )
            }
        }
    }
}
