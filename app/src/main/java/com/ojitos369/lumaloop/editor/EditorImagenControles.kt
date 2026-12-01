package com.ojitos369.lumaloop.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ojitos369.lumaloop.editor.logica.AsideroRecorte
import com.ojitos369.lumaloop.editor.logica.Marco
import com.ojitos369.lumaloop.editor.logica.ProporcionRecorte
import com.ojitos369.lumaloop.editor.logica.RecorteNormalizado
import com.ojitos369.lumaloop.editor.logica.desplazarRecorteConImagen
import com.ojitos369.lumaloop.editor.logica.escalarRecorteConImagen
import com.ojitos369.lumaloop.editor.logica.moverAsideroRecorte
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Iconos propios para el editor estilo Galaxy (no modifican `Iconos.kt`). */
internal object IconosEditor {
    private fun icono(nombre: String, trazo: String): ImageVector =
        ImageVector.Builder(nombre, 24.dp, 24.dp, 24f, 24f).apply {
            addPath(
                pathData = PathParser().parsePathString(trazo).toNodes(),
                pathFillType = PathFillType.NonZero,
                fill = SolidColor(Color.Black),
            )
        }.build()

    val Rehacer = icono("Rehacer", "M18.4 10.6C16.55 8.99 14.15 8 11.5 8c-4.65 0-8.58 3.03-9.96 7.22L3.9 16c1.05-3.19 4.05-5.5 7.6-5.5 1.95 0 3.73.72 5.12 1.88L13 16h9V7l-3.6 3.6z")
    val Recortar = icono("Recortar", "M17 15h2V7c0-1.1-.9-2-2-2H9v2h8v8zM7 17V1H5v4H1v2h4v10c0 1.1.9 2 2 2h10v4h2v-4h4v-2H7z")
    val Filtros = icono("Filtros", "M12 22C6.49 22 2 17.51 2 12S6.49 2 12 2s10 4.04 10 9c0 3.31-2.69 6-6 6h-1.77c-.28 0-.5.22-.5.5 0 .12.05.23.13.33.41.47.64 1.06.64 1.67A2.5 2.5 0 0 1 12 22zm0-18c-4.41 0-8 3.59-8 8s3.59 8 8 8c.28 0 .5-.22.5-.5a.54.54 0 0 0-.14-.35c-.41-.46-.63-1.05-.63-1.65a2.5 2.5 0 0 1 2.5-2.5H16c2.21 0 4-1.79 4-4 0-3.86-3.59-7-8-7z")
    val AjustesTono = icono("AjustesTono", "M12 3c-4.97 0-9 4.03-9 9s4.03 9 9 9 9-4.03 9-9-4.03-9-9-9zm0 16V5c3.86 0 7 3.14 7 7s-3.14 7-7 7z")
    val Dibujar = icono("Dibujar", "M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04a1.0 1.0 0 0 0 0-1.41l-2.34-2.34a1.0 1.0 0 0 0-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z")
    val Rotar90 = icono("Rotar90", "M15.55 5.55L11 1v3.07C7.06 4.56 4 7.92 4 12s3.05 7.44 7 7.93v-2.02c-2.84-.48-5-2.94-5-5.91s2.16-5.43 5-5.91V10l4.55-4.45zM19.93 11c-.17-1.39-.72-2.73-1.62-3.89l-1.42 1.42c.54.75.88 1.6 1.02 2.47h2.02zM13 17.9v2.02c1.39-.17 2.74-.71 3.9-1.61l-1.44-1.44c-.75.54-1.59.89-2.46 1.03zm3.89-2.42l1.42 1.41c.9-1.16 1.45-2.5 1.62-3.89h-2.02c-.14.87-.48 1.72-1.02 2.48z")
    val Voltear = icono("Voltear", "M15 21h2v-2h-2v2zm4-12h2V7h-2v2zM3 5v14c0 1.1.9 2 2 2h4v-2H5V5h4V3H5c-1.1 0-2 .9-2 2zm16-2v2h2c0-1.1-.9-2-2-2zm-8 20h2V1h-2v22zm8-6h2v-2h-2v2zM15 5h2V3h-2v2zm4 8h2v-2h-2v2zm0 8c1.1 0 2-.9 2-2h-2v2z")
    val Comparar = icono("Comparar", "M10 3H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h5v2h2V1h-2v2zm0 15H5l5-6v6zm9-15h-5v2h5v13l-5-6v9h5c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2z")
    val Limpiar = icono("Limpiar", "M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z")
}

/**
 * Superposición interactiva de recorte estilo Galaxy: velo oscuro exterior, rejilla 3×3,
 * escuadras en las esquinas y barras en los bordes.
 */
@Composable
internal fun CapaRecorteInteractivo(
    marco: Marco,
    recorte: RecorteNormalizado,
    proporcion: ProporcionRecorte,
    vertical: Boolean,
    ratioPantalla: Float,
    anchoImg: Int,
    altoImg: Int,
    alCambiar: (RecorteNormalizado) -> Unit,
    alSoltar: () -> Unit,
    alFijarVista: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val densidad = LocalDensity.current
    val radioAsideroPx = with(densidad) { 28.dp.toPx() }
    val largoEscuadra = with(densidad) { 20.dp.toPx() }
        val grosorMarco = with(densidad) { 1.dp.toPx() }
    val grosorAsidero = with(densidad) { 4.dp.toPx() }

    val recorteActual by rememberUpdatedState(recorte)
    val propActual by rememberUpdatedState(proporcion)
    val verticalActual by rememberUpdatedState(vertical)
    val ratioPantallaActual by rememberUpdatedState(ratioPantalla)
    val marcoActual by rememberUpdatedState(marco)
    val fijarVistaActual by rememberUpdatedState(alFijarVista)
    val imgAncho by rememberUpdatedState(anchoImg)
    val imgAlto by rememberUpdatedState(altoImg)
    var asideroActivo by remember { mutableStateOf<AsideroRecorte?>(null) }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // Un dedo sobre un asidero redimensiona el marco; en cualquier otro punto, o con dos dedos,
                // se mueve/escala la imagen (el marco queda fijo y centrado).
                awaitEachGesture {
                    val primero = awaitFirstDown(requireUnconsumed = false)
                    val m0 = marcoActual
                    if (m0.ancho <= 0f || m0.alto <= 0f) return@awaitEachGesture
                    val asidero = detectarAsidero(primero.position, m0, recorteActual, radioAsideroPx)
                        ?.takeIf { it != AsideroRecorte.CENTRO }
                    asideroActivo = asidero
                    if (asidero != null) fijarVistaActual(true)
                    var movido = false
                    do {
                        val ev = awaitPointerEvent()
                        val m = marcoActual
                        if (m.ancho <= 0f || m.alto <= 0f) break
                        val pulsados = ev.changes.count { it.pressed }
                        if (pulsados >= 2 || asidero == null) {
                            val zoom = if (pulsados >= 2) ev.calculateZoom() else 1f
                            val pan = ev.calculatePan()
                            if (zoom != 1f || pan != Offset.Zero) {
                                var nuevo = recorteActual
                                if (zoom != 1f) nuevo = escalarRecorteConImagen(nuevo, zoom)
                                nuevo = desplazarRecorteConImagen(nuevo, pan.x / m.ancho, pan.y / m.alto)
                                movido = true
                                alCambiar(nuevo)
                                ev.changes.forEach { it.consume() }
                            }
                        } else {
                            val c = ev.changes.firstOrNull { it.id == primero.id } ?: break
                            val d = c.positionChange()
                            if (d != Offset.Zero) {
                                movido = true
                                c.consume()
                                alCambiar(
                                    moverAsideroRecorte(
                                        recorte = recorteActual,
                                        asidero = asidero,
                                        dx = d.x / m.ancho,
                                        dy = d.y / m.alto,
                                        proporcion = propActual,
                                        vertical = verticalActual,
                                        ratioPantalla = ratioPantallaActual,
                                        anchoImg = imgAncho,
                                        altoImg = imgAlto,
                                    ),
                                )
                            }
                        }
                    } while (ev.changes.any { it.pressed })
                    asideroActivo = null
                    fijarVistaActual(false)
                    if (movido) alSoltar()
                }
            },
    ) {
        if (marco.ancho <= 0f || marco.alto <= 0f) return@Canvas
        val izq = marco.x + recorte.izq * marco.ancho
        val arr = marco.y + recorte.arr * marco.alto
        val der = marco.x + recorte.der * marco.ancho
        val aba = marco.y + recorte.aba * marco.alto
        val w = (der - izq).coerceAtLeast(1f)
        val h = (aba - arr).coerceAtLeast(1f)

        // Velo oscuro en las 4 bandas fuera del recorte.
        val velo = Color(0x99000000)
        drawRect(velo, Offset.Zero, Size(size.width, arr.coerceAtLeast(0f)))
        drawRect(velo, Offset(0f, aba), Size(size.width, (size.height - aba).coerceAtLeast(0f)))
        drawRect(velo, Offset(0f, arr), Size(izq.coerceAtLeast(0f), h))
        drawRect(velo, Offset(der, arr), Size((size.width - der).coerceAtLeast(0f), h))

        // Rejilla 3×3 (regla de tercios).
        val alfaRejilla = if (asideroActivo != null) 0.65f else 0.35f
        val colorRejilla = Color.White.copy(alpha = alfaRejilla)
        for (k in 1..2) {
            val x = izq + w * (k / 3f)
            val y = arr + h * (k / 3f)
            drawLine(colorRejilla, Offset(x, arr), Offset(x, aba), 1f)
            drawLine(colorRejilla, Offset(izq, y), Offset(der, y), 1f)
        }

        // Borde del recorte.
        drawRect(Color.White.copy(alpha = 0.9f), Offset(izq, arr), Size(w, h), style = Stroke(grosorMarco))

        // Escuadras en las 4 esquinas.
        val e = minOf(largoEscuadra, w * 0.35f, h * 0.35f)
        val escuadras = Path().apply {
            moveTo(izq, arr + e); lineTo(izq, arr); lineTo(izq + e, arr)
            moveTo(der - e, arr); lineTo(der, arr); lineTo(der, arr + e)
            moveTo(izq, aba - e); lineTo(izq, aba); lineTo(izq + e, aba)
            moveTo(der - e, aba); lineTo(der, aba); lineTo(der, aba - e)
        }
        drawPath(escuadras, Color.White, style = Stroke(grosorAsidero, cap = StrokeCap.Square))
    }
}

private fun detectarAsidero(
    pos: Offset,
    marco: Marco,
    r: RecorteNormalizado,
    radio: Float,
): AsideroRecorte? {
    val izq = marco.x + r.izq * marco.ancho
    val arr = marco.y + r.arr * marco.alto
    val der = marco.x + r.der * marco.ancho
    val aba = marco.y + r.aba * marco.alto

    val esquinas = listOf(
        AsideroRecorte.SUP_IZQ to Offset(izq, arr),
        AsideroRecorte.SUP_DER to Offset(der, arr),
        AsideroRecorte.INF_IZQ to Offset(izq, aba),
        AsideroRecorte.INF_DER to Offset(der, aba),
    )
    esquinas.minByOrNull { hypot(pos.x - it.second.x, pos.y - it.second.y) }?.let {
        if (hypot(pos.x - it.second.x, pos.y - it.second.y) <= radio) return it.first
    }

    val cx = (izq + der) / 2f
    val cy = (arr + aba) / 2f
    val bordes = listOf(
        AsideroRecorte.ARRIBA to Offset(cx, arr),
        AsideroRecorte.ABAJO to Offset(cx, aba),
        AsideroRecorte.IZQUIERDA to Offset(izq, cy),
        AsideroRecorte.DERECHA to Offset(der, cy),
    )
    bordes.minByOrNull { hypot(pos.x - it.second.x, pos.y - it.second.y) }?.let {
        if (hypot(pos.x - it.second.x, pos.y - it.second.y) <= radio) return it.first
    }

    // Si toca cerca de cualquier lado dentro de la tolerancia.
    if (pos.x in (izq - radio)..(der + radio) && pos.y in (arr - radio)..(aba + radio)) {
        return AsideroRecorte.CENTRO
    }
    return null
}

/** Regla horizontal de enderezado estilo Samsung Galaxy (-45° a +45°). */
@Composable
internal fun ReglaEnderezadoGalaxy(
    grados: Float,
    alCambiar: (Float) -> Unit,
    alSoltar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gradosActual by rememberUpdatedState(grados)
    val acento = Color(0xFFFFD60A)

    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(if (abs(grados) >= 0.05f) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                .clickable {
                    if (abs(grados) >= 0.05f) {
                        alCambiar(0f)
                        alSoltar()
                    }
                }
                .padding(horizontal = 10.dp, vertical = 2.dp),
        ) {
            val redondeado = (grados * 10f).roundToInt() / 10f
            val texto = when {
                abs(redondeado) < 0.05f -> "0°"
                redondeado > 0f -> "+${if (redondeado % 1f == 0f) redondeado.toInt().toString() else redondeado.toString()}°"
                else -> "${if (redondeado % 1f == 0f) redondeado.toInt().toString() else redondeado.toString()}°"
            }
            Text(
                texto,
                color = if (abs(grados) >= 0.05f) acento else Paleta.VisorTexto.copy(alpha = 0.8f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(38.dp)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { cambio, dragX ->
                            cambio.consume()
                            val pxPorGrado = (size.width / 26f).coerceAtLeast(6f)
                            val nuevo = (gradosActual - dragX / pxPorGrado).coerceIn(-45f, 45f)
                            val conIman = if (abs(nuevo) < 0.4f) 0f else nuevo
                            alCambiar(conIman)
                        },
                        onDragEnd = alSoltar,
                        onDragCancel = alSoltar,
                    )
                },
        ) {
            val centroX = size.width / 2f
            val pxPorGrado = size.width / 26f
            val baseY = size.height * 0.72f

            for (deg in -45..45) {
                val x = centroX + (deg - grados) * pxPorGrado
                if (x < 0f || x > size.width) continue
                val esCero = deg == 0
                val esMayor = deg % 5 == 0
                val altoTick = when {
                    esCero -> 16.dp.toPx()
                    esMayor -> 11.dp.toPx()
                    else -> 6.dp.toPx()
                }
                val distCentro = abs(x - centroX) / (size.width / 2f)
                val alpha = (1f - distCentro * 0.8f).coerceIn(0.15f, 1f)
                val color = if (esCero) acento.copy(alpha = alpha) else Color.White.copy(alpha = if (esMayor) alpha else alpha * 0.55f)
                drawLine(color, Offset(x, baseY - altoTick), Offset(x, baseY), if (esMayor) 2f else 1.2f)
            }

            // Aguja fija al centro.
            drawLine(acento, Offset(centroX, baseY - 22.dp.toPx()), Offset(centroX, baseY + 4.dp.toPx()), 2.5.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

/** Deslizador fino estilo Galaxy con soporte bipolar (marca en 0) o unipolar (0..1). */
@Composable
internal fun DeslizadorGalaxy(
    valor: Float,
    rango: ClosedFloatingPointRange<Float>,
    etiqueta: String,
    valorTexto: String,
    alCambiar: (Float) -> Unit,
    alSoltar: () -> Unit,
    alReiniciar: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val rangoMin = rango.start
    val rangoMax = rango.endInclusive
    val amplitud = (rangoMax - rangoMin).coerceAtLeast(1e-4f)
    val estadoValor by rememberUpdatedState(valor)
    val acento = Paleta.AcentoOscuro
    var anchoPx by remember { mutableFloatStateOf(1f) }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(etiqueta, color = Paleta.VisorTexto.copy(alpha = 0.85f), fontSize = 12.sp)
            Text(
                valorTexto,
                color = acento,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = if (alReiniciar != null) Modifier.clickable(onClick = alReiniciar) else Modifier,
            )
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .pointerInput(rangoMin, rangoMax) {
                    detectTapGestures { pos ->
                        val pad = 12.dp.toPx()
                        val util = (size.width.toFloat() - 2 * pad).coerceAtLeast(1f)
                        val frac = ((pos.x - pad) / util).coerceIn(0f, 1f)
                        var v = rangoMin + frac * amplitud
                        if (rangoMin < 0f && rangoMax > 0f && abs(v) < amplitud * 0.02f) v = 0f
                        alCambiar(v)
                        alSoltar()
                    }
                }
                .pointerInput(rangoMin, rangoMax) {
                    detectHorizontalDragGestures(
                        onDragStart = { pos ->
                            anchoPx = size.width.toFloat().coerceAtLeast(1f)
                            val pad = 12.dp.toPx()
                            val util = (anchoPx - 2 * pad).coerceAtLeast(1f)
                            val frac = ((pos.x - pad) / util).coerceIn(0f, 1f)
                            alCambiar(rangoMin + frac * amplitud)
                        },
                        onHorizontalDrag = { cambio, _ ->
                            cambio.consume()
                            val pad = 12.dp.toPx()
                            val util = (size.width.toFloat() - 2 * pad).coerceAtLeast(1f)
                            val frac = ((cambio.position.x - pad) / util).coerceIn(0f, 1f)
                            var v = rangoMin + frac * amplitud
                            if (rangoMin < 0f && rangoMax > 0f && abs(v) < amplitud * 0.02f) v = 0f
                            alCambiar(v)
                        },
                        onDragEnd = alSoltar,
                        onDragCancel = alSoltar,
                    )
                },
        ) {
            val pad = 12.dp.toPx()
            val util = (size.width - 2 * pad).coerceAtLeast(1f)
            val cy = size.height / 2f
            val fracActual = ((estadoValor - rangoMin) / amplitud).coerceIn(0f, 1f)
            val xPulgar = pad + fracActual * util

            // Pista de fondo.
            drawLine(Color.White.copy(alpha = 0.25f), Offset(pad, cy), Offset(pad + util, cy), 3.dp.toPx(), cap = StrokeCap.Round)

            // Pista activa: desde 0 (si es bipolar) o desde el inicio (si es 0..1).
            val fracOrigen = if (rangoMin < 0f && rangoMax > 0f) (-rangoMin / amplitud) else 0f
            val xOrigen = pad + fracOrigen * util
            drawLine(acento, Offset(xOrigen, cy), Offset(xPulgar, cy), 3.dp.toPx(), cap = StrokeCap.Round)

            // Marca central en 0 para rangos bipolares.
            if (rangoMin < 0f && rangoMax > 0f) {
                drawCircle(Color.White.copy(alpha = 0.7f), 2.5.dp.toPx(), Offset(xOrigen, cy))
            }

            // Pulgar.
            drawCircle(Color.White, 8.dp.toPx(), Offset(xPulgar, cy))
            drawCircle(acento, 4.dp.toPx(), Offset(xPulgar, cy))
        }
    }
}

/** Círculo seleccionable de color para el modo Dibujar. */
@Composable
internal fun BotonColorDibujo(color: Color, seleccionado: Boolean, alClic: () -> Unit) {
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (seleccionado) 3.dp else 1.dp,
                color = if (seleccionado) Paleta.AcentoOscuro else Color.White.copy(alpha = 0.5f),
                shape = CircleShape,
            )
            .clickable(onClick = alClic),
    )
}
