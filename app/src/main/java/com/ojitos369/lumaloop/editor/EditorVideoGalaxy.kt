package com.ojitos369.lumaloop.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/*
 * Componentes específicos del editor de video estilo Galaxy que no existen en ui/ControlesGalaxy.kt
 * (iconos propios de video, píldora de reproducción y deslizador de volumen).
 */

private fun iconoTrazo(nombre: String, grosor: Float = 1.7f, cuerpo: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(nombre, 24.dp, 24.dp, 24f, 24f).apply {
        path(
            stroke = SolidColor(Color.White), strokeLineWidth = grosor, strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round, pathBuilder = cuerpo,
        )
    }.build()

private fun iconoRelleno(nombre: String, cuerpo: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(nombre, 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.White), pathBuilder = cuerpo)
    }.build()

private fun PathBuilder.circulo(cx: Float, cy: Float, r: Float) {
    moveTo(cx - r, cy)
    arcToRelative(r, r, 0f, true, true, 2 * r, 0f)
    arcToRelative(r, r, 0f, true, true, -2 * r, 0f)
    close()
}

internal object IconosVideoGalaxy {
    val Play = iconoRelleno("VPlay") { moveTo(7f, 4.5f); lineTo(19f, 12f); lineTo(7f, 19.5f); close() }
    val Pausa = iconoRelleno("VPausa") {
        moveTo(6.5f, 5f); lineTo(10f, 5f); lineTo(10f, 19f); lineTo(6.5f, 19f); close()
        moveTo(14f, 5f); lineTo(17.5f, 5f); lineTo(17.5f, 19f); lineTo(14f, 19f); close()
    }
    val Recortar = iconoTrazo("VRecortar") {
        circulo(6.5f, 17.5f, 2.8f); circulo(17.5f, 17.5f, 2.8f)
        moveTo(8.3f, 15.4f); lineTo(17f, 3.5f)
        moveTo(15.7f, 15.4f); lineTo(7f, 3.5f)
    }
    val Altavoz = iconoTrazo("VAltavoz") {
        moveTo(3.5f, 9f); lineTo(7.5f, 9f); lineTo(12.5f, 5f); lineTo(12.5f, 19f); lineTo(7.5f, 15f); lineTo(3.5f, 15f); close()
        moveTo(16f, 9f); quadTo(18f, 12f, 16f, 15f)
        moveTo(18.5f, 6.5f); quadTo(22.5f, 12f, 18.5f, 17.5f)
    }
    val AltavozSilenciado = iconoTrazo("VAltavozSil") {
        moveTo(3.5f, 9f); lineTo(7.5f, 9f); lineTo(12.5f, 5f); lineTo(12.5f, 19f); lineTo(7.5f, 15f); lineTo(3.5f, 15f); close()
        moveTo(16f, 9.5f); lineTo(21f, 14.5f)
        moveTo(21f, 9.5f); lineTo(16f, 14.5f)
    }
    val Siguiente = iconoTrazo("VSiguiente") { moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f) }
    val Cerrar = iconoTrazo("VCerrar") { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) }
}

@Composable
internal fun BarraSuperiorListoVideo(alListo: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = alListo)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                "Listo",
                color = ColoresGalaxy.Texto,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
internal fun BotonIconoGalaxyV(icono: ImageVector, descripcion: String, activo: Boolean, alPulsar: () -> Unit, tam: Dp = 48.dp) {
    Box(
        Modifier.size(tam).clip(CircleShape).clickable(enabled = activo, onClick = alPulsar),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icono, descripcion, tint = if (activo) ColoresGalaxy.Texto else ColoresGalaxy.TextoApagado, modifier = Modifier.size(24.dp))
    }
}

/** Deslizador fino de volumen estilo Samsung (v_Audio.png): línea fina con perilla circular blanca. */
@Composable
internal fun DeslizadorVolumenGalaxy(
    valor: Int,
    habilitado: Boolean,
    alCambiar: (Int) -> Unit,
    alSoltar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val valorActual by rememberUpdatedState(valor.coerceIn(0, 100))
    val habilitadoActual by rememberUpdatedState(habilitado)
    val cambiarActual by rememberUpdatedState(alCambiar)
    val soltarActual by rememberUpdatedState(alSoltar)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    if (!habilitadoActual) return@detectTapGestures
                    val pad = 12.dp.toPx()
                    val util = (size.width.toFloat() - 2f * pad).coerceAtLeast(1f)
                    val frac = ((pos.x - pad) / util).coerceIn(0f, 1f)
                    cambiarActual((frac * 100f).roundToInt())
                    soltarActual()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { pos ->
                        if (!habilitadoActual) return@detectHorizontalDragGestures
                        val pad = 12.dp.toPx()
                        val util = (size.width.toFloat() - 2f * pad).coerceAtLeast(1f)
                        val frac = ((pos.x - pad) / util).coerceIn(0f, 1f)
                        cambiarActual((frac * 100f).roundToInt())
                    },
                    onHorizontalDrag = { cambio, _ ->
                        if (!habilitadoActual) return@detectHorizontalDragGestures
                        cambio.consume()
                        val pad = 12.dp.toPx()
                        val util = (size.width.toFloat() - 2f * pad).coerceAtLeast(1f)
                        val frac = ((cambio.position.x - pad) / util).coerceIn(0f, 1f)
                        cambiarActual((frac * 100f).roundToInt())
                    },
                    onDragEnd = { if (habilitadoActual) soltarActual() },
                    onDragCancel = { if (habilitadoActual) soltarActual() },
                )
            },
    ) {
        val pad = 12.dp.toPx()
        val util = (size.width - 2f * pad).coerceAtLeast(1f)
        val cy = size.height / 2f
        val frac = (valorActual / 100f).coerceIn(0f, 1f)
        val xPerilla = pad + frac * util
        val grosorPista = 2.5.dp.toPx()
        val radioPerilla = 8.dp.toPx()
        val trazoPerilla = 2.5.dp.toPx()
        val colorInactivo = Color(0xFF555555)
        val colorActivo = if (habilitado) ColoresGalaxy.Texto else ColoresGalaxy.TextoApagado

        drawLine(colorInactivo, Offset(pad, cy), Offset(pad + util, cy), grosorPista, cap = StrokeCap.Round)
        if (xPerilla > pad) {
            drawLine(colorActivo, Offset(pad, cy), Offset(xPerilla, cy), grosorPista, cap = StrokeCap.Round)
        }
        drawCircle(ColoresGalaxy.Fondo, radioPerilla, Offset(xPerilla, cy))
        drawCircle(colorActivo, radioPerilla, Offset(xPerilla, cy), style = Stroke(width = trazoPerilla))
    }
}

/** «▶ 0:03 / 0:03» (Recortar) o con barra de progreso (resto de pestañas). */
@Composable
internal fun PildoraReproduccionGalaxyV(
    reproduciendo: Boolean,
    posicionMs: Long,
    duracionMs: Long,
    conBarra: Boolean,
    alAlternar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Color(0xFF1C1C1C)).clickable(onClick = alAlternar)
            .padding(start = 14.dp, end = 18.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (reproduciendo) IconosVideoGalaxy.Pausa else IconosVideoGalaxy.Play,
            if (reproduciendo) "Pausa" else "Reproducir",
            tint = ColoresGalaxy.Texto,
            modifier = Modifier.size(22.dp),
        )
        if (conBarra) {
            val f = if (duracionMs > 0) (posicionMs.toFloat() / duracionMs).coerceIn(0f, 1f) else 0f
            Canvas(Modifier.padding(horizontal = 12.dp).width(150.dp).height(4.dp)) {
                val r = CornerRadius(size.height / 2f)
                drawRoundRect(Color(0xFF555555), cornerRadius = r)
                drawRoundRect(Color.White, size = size.copy(width = size.width * f), cornerRadius = r)
            }
        } else Spacer(Modifier.width(8.dp))
        Text(
            "${CalculoEditorVideo.formatoCorto(posicionMs)} / ${CalculoEditorVideo.formatoCorto(duracionMs)}",
            color = ColoresGalaxy.Texto, fontSize = 15.sp, fontWeight = FontWeight.Medium,
        )
    }
}
