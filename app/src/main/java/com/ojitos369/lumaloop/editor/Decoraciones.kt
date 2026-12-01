package com.ojitos369.lumaloop.editor

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class HerramientaDibujo { PLUMA, RESALTADOR, MOSAICO, BORRADOR }

enum class ModoDecoracion { DIBUJAR, STICKERS, TEXTO }

sealed interface Decoracion {
    val id: Long
}

data class TrazoDeco(
    override val id: Long,
    val herramienta: HerramientaDibujo,
    val color: Int,
    val grosor: Float, /* fracción del lado menor */
    val puntos: List<Offset>,
) : Decoracion

data class StickerDeco(
    override val id: Long,
    val emoji: String,
    val centro: Offset,
    val escala: Float = 1f,
    val rotacion: Float = 0f,
) : Decoracion

data class TextoDeco(
    override val id: Long,
    val texto: String,
    val color: Int,
    val conFondo: Boolean,
    val centro: Offset,
    val escala: Float = 1f,
    val rotacion: Float = 0f,
) : Decoracion

internal val AMARILLO_ACTIVO_DECO = Color(0xFFFFC107)
internal val FONDO_TARJETA_DECO = Color(0xFF1E1E1E)
internal val FONDO_HERRAMIENTA_ACTIVA_DECO = Color(0xFF3A3A3A)

internal const val GROSOR_MIN_DECO = 0.004f
internal const val GROSOR_MAX_DECO = 0.045f
internal const val FRACCION_BLOQUE_MOSAICO = 0.02f
internal const val FRACCION_BASE_STICKER = 0.16f
internal const val FRACCION_BASE_TEXTO = 0.12f

/** Paleta de 8 colores estándar (blanco, negro, rojo, naranja, amarillo, verde, azul, morado). */
val COLORES_DECORACION: List<Int> = listOf(
    0xFFFFFFFF.toInt(),
    0xFF000000.toInt(),
    0xFFE53935.toInt(),
    0xFFFB8C00.toInt(),
    0xFFFDD835.toInt(),
    0xFF43A047.toInt(),
    0xFF1E88E5.toInt(),
    0xFF8E24AA.toInt(),
)

/** Cuadrícula base de 54 emojis comunes para stickers. */
val EMOJIS_DECORACION: List<String> = listOf(
    "😀", "😂", "🥹", "😍", "🤩", "😎",
    "🥳", "😜", "🤔", "😴", "😭", "🤯",
    "❤️", "🧡", "💛", "💚", "💙", "💜",
    "🖤", "🤍", "💖", "🔥", "✨", "⭐",
    "🌟", "💫", "⚡", "💥", "🎉", "🎊",
    "👍", "👎", "👏", "🙌", "🙏", "✌️",
    "🤟", "🫶", "💪", "👀", "👑", "💎",
    "🌈", "☀️", "🌙", "🌸", "🌹", "🍀",
    "🎵", "📸", "🎬", "🏆", "🚀", "💯",
)

private object IconosDeco {
    private fun icono(nombre: String, trazo: String): ImageVector =
        ImageVector.Builder(nombre, 24.dp, 24.dp, 24f, 24f).apply {
            addPath(
                pathData = PathParser().parsePathString(trazo).toNodes(),
                pathFillType = PathFillType.NonZero,
                fill = SolidColor(Color.Black),
            )
        }.build()

    val Rehacer = icono(
        "RehacerDeco",
        "M18.4 10.6C16.55 8.99 14.15 8 11.5 8c-4.65 0-8.58 3.03-9.96 7.22L3.9 16c1.05-3.19 4.05-5.5 7.6-5.5 1.95 0 3.73.72 5.12 1.88L13 16h9V7l-3.6 3.6z",
    )
    val Papelera = icono(
        "PapeleraDeco",
        "M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z",
    )
    val Texto = icono(
        "TextoDeco",
        "M5 4v3h5.5v12h3V7H19V4z",
    )
}

/** Calcula el siguiente identificador único para una nueva decoración. */
fun siguienteIdDecoracion(lista: List<Decoracion>): Long =
    (lista.maxOfOrNull { it.id } ?: 0L) + 1L

/** Agrega [decoracion] al final de [lista] (si ya existe su id, la reemplaza). */
fun agregarDecoracion(lista: List<Decoracion>, decoracion: Decoracion): List<Decoracion> =
    if (lista.any { it.id == decoracion.id }) {
        lista.map { if (it.id == decoracion.id) decoracion else it }
    } else {
        lista + decoracion
    }

/** Reemplaza la decoración con el mismo `id` dentro de [lista]. */
fun actualizarDecoracion(lista: List<Decoracion>, decoracion: Decoracion): List<Decoracion> =
    lista.map { if (it.id == decoracion.id) decoracion else it }

/** Elimina de [lista] la decoración cuyo `id` coincide con [id]. */
fun eliminarDecoracion(lista: List<Decoracion>, id: Long): List<Decoracion> =
    lista.filterNot { it.id == id }

/** Pila de historial (deshacer / rehacer) para la lista de decoraciones o trazos. */
class PilaDibujo(
    inicial: List<Decoracion> = emptyList(),
    private val capacidad: Int = 60,
) {
    private val pasado = ArrayDeque<List<Decoracion>>()
    private val futuro = ArrayDeque<List<Decoracion>>()

    var actual: List<Decoracion> = inicial
        private set

    val puedeDeshacer: Boolean get() = pasado.isNotEmpty()
    val puedeRehacer: Boolean get() = futuro.isNotEmpty()

    /** Registra un nuevo estado si difiere del actual; limpia la rama de rehacer. */
    fun registrar(nuevo: List<Decoracion>): Boolean {
        if (nuevo == actual) return false
        pasado.addLast(actual)
        while (pasado.size > capacidad) pasado.removeFirst()
        actual = nuevo
        futuro.clear()
        return true
    }

    fun deshacer(): List<Decoracion>? {
        if (pasado.isEmpty()) return null
        futuro.addLast(actual)
        actual = pasado.removeLast()
        return actual
    }

    fun rehacer(): List<Decoracion>? {
        if (futuro.isEmpty()) return null
        pasado.addLast(actual)
        actual = futuro.removeLast()
        return actual
    }
}

/** Convierte un punto normalizado `(0..1, 0..1)` a píxeles sobre un lienzo [ancho]×[alto]. */
fun normalizadoAPixel(punto: Offset, ancho: Float, alto: Float): Offset =
    Offset(punto.x * ancho, punto.y * alto)

/** Convierte un punto en píxeles sobre [ancho]×[alto] a coordenadas normalizadas acotadas a `[0..1]`. */
fun pixelANormalizado(pixel: Offset, ancho: Float, alto: Float): Offset =
    if (ancho <= 0f || alto <= 0f) {
        Offset.Zero
    } else {
        Offset(
            (pixel.x / ancho).coerceIn(0f, 1f),
            (pixel.y / alto).coerceIn(0f, 1f),
        )
    }

/** Convierte un grosor normalizado respecto al lado menor a píxeles. */
fun grosorAPixeles(grosor: Float, ancho: Float, alto: Float): Float =
    (grosor * min(ancho, alto)).coerceAtLeast(1f)

/** Tamaño de celda del mosaico (~2 % del lado menor del lienzo). */
fun tamanoBloqueMosaicoPx(ancho: Float, alto: Float): Float =
    (min(ancho, alto) * FRACCION_BLOQUE_MOSAICO).coerceAtLeast(4f)

/** Distancia euclidiana en píxeles entre el punto [p] y el segmento `[a, b]`. */
fun distanciaPuntoASegmento(p: Offset, a: Offset, b: Offset): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val len2 = dx * dx + dy * dy
    if (len2 <= 1e-6f) return hypot(p.x - a.x, p.y - a.y)
    val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / len2).coerceIn(0f, 1f)
    return hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
}

/** Indica si [trazo] toca el punto normalizado [puntoNorm] dentro de un lienzo [ancho]×[alto]. */
fun trazoTocaPunto(
    trazo: TrazoDeco,
    puntoNorm: Offset,
    ancho: Float,
    alto: Float,
    radioExtraPx: Float = 16f,
): Boolean {
    if (trazo.puntos.isEmpty() || ancho <= 0f || alto <= 0f) return false
    val p = normalizadoAPixel(puntoNorm, ancho, alto)
    val umbral = grosorAPixeles(trazo.grosor, ancho, alto) / 2f + radioExtraPx
    if (trazo.puntos.size == 1) {
        val c = normalizadoAPixel(trazo.puntos[0], ancho, alto)
        return hypot(p.x - c.x, p.y - c.y) <= umbral
    }
    for (i in 0 until trazo.puntos.lastIndex) {
        val a = normalizadoAPixel(trazo.puntos[i], ancho, alto)
        val b = normalizadoAPixel(trazo.puntos[i + 1], ancho, alto)
        if (distanciaPuntoASegmento(p, a, b) <= umbral) return true
    }
    return false
}

/** Elimina todos los trazos de dibujo que toquen [puntoNorm] (mantiene stickers y textos). */
fun borrarTrazosEnPunto(
    lista: List<Decoracion>,
    puntoNorm: Offset,
    ancho: Float,
    alto: Float,
    radioExtraPx: Float = 16f,
): List<Decoracion> = lista.filterNot { deco ->
    deco is TrazoDeco && trazoTocaPunto(deco, puntoNorm, ancho, alto, radioExtraPx)
}

/** Celdas `(col, fila)` de la rejilla de mosaico cubiertas por el trazo [puntos] con [grosor]. */
fun celdasMosaicoDeTrazo(
    puntos: List<Offset>,
    grosor: Float,
    ancho: Float,
    alto: Float,
): List<Pair<Int, Int>> {
    if (puntos.isEmpty() || ancho <= 0f || alto <= 0f) return emptyList()
    val bloque = tamanoBloqueMosaicoPx(ancho, alto)
    val maxCol = ceil(ancho / bloque).toInt().coerceAtLeast(1) - 1
    val maxFila = ceil(alto / bloque).toInt().coerceAtLeast(1) - 1
    val radio = max(grosorAPixeles(grosor, ancho, alto) / 2f, bloque * 0.55f)
    val visitadas = LinkedHashSet<Pair<Int, Int>>()

    fun marcarCerca(a: Offset, b: Offset) {
        val minX = (min(a.x, b.x) - radio).coerceIn(0f, ancho)
        val maxX = (max(a.x, b.x) + radio).coerceIn(0f, ancho)
        val minY = (min(a.y, b.y) - radio).coerceIn(0f, alto)
        val maxY = (max(a.y, b.y) + radio).coerceIn(0f, alto)
        val c0 = floor(minX / bloque).toInt().coerceIn(0, maxCol)
        val c1 = floor(maxX / bloque).toInt().coerceIn(0, maxCol)
        val f0 = floor(minY / bloque).toInt().coerceIn(0, maxFila)
        val f1 = floor(maxY / bloque).toInt().coerceIn(0, maxFila)
        for (f in f0..f1) {
            val cy = (f + 0.5f) * bloque
            for (c in c0..c1) {
                val cx = (c + 0.5f) * bloque
                if (distanciaPuntoASegmento(Offset(cx, cy), a, b) <= radio + bloque * 0.35f) {
                    visitadas.add(c to f)
                }
            }
        }
    }

    val p0 = normalizadoAPixel(puntos[0], ancho, alto)
    if (puntos.size == 1) {
        marcarCerca(p0, p0)
    } else {
        var prev = p0
        for (i in 1 until puntos.size) {
            val cur = normalizadoAPixel(puntos[i], ancho, alto)
            marcarCerca(prev, cur)
            prev = cur
        }
    }
    return visitadas.toList()
}

/** Busca de arriba hacia abajo el primer sticker o texto que contiene [puntoNorm]. */
fun buscarDecoracionMovibleEnPunto(
    lista: List<Decoracion>,
    puntoNorm: Offset,
    ancho: Float,
    alto: Float,
): Decoracion? {
    if (ancho <= 0f || alto <= 0f) return null
    val p = normalizadoAPixel(puntoNorm, ancho, alto)
    val menor = min(ancho, alto)
    for (deco in lista.asReversed()) {
        when (deco) {
            is StickerDeco -> {
                val c = normalizadoAPixel(deco.centro, ancho, alto)
                val radio = (menor * FRACCION_BASE_STICKER * deco.escala * 0.65f).coerceAtLeast(32f)
                if (hypot(p.x - c.x, p.y - c.y) <= radio) return deco
            }
            is TextoDeco -> {
                val c = normalizadoAPixel(deco.centro, ancho, alto)
                val (mediaW, mediaH) = semiDimensionesTextoPx(deco, menor)
                val rad = -deco.rotacion * PI / 180.0
                val dx = p.x - c.x
                val dy = p.y - c.y
                val lx = (dx * cos(rad) - dy * sin(rad)).toFloat()
                val ly = (dx * sin(rad) + dy * cos(rad)).toFloat()
                if (abs(lx) <= mediaW + 24f && abs(ly) <= mediaH + 20f) return deco
            }
            is TrazoDeco -> Unit
        }
    }
    return null
}

private fun semiDimensionesTextoPx(deco: TextoDeco, menorLado: Float): Pair<Float, Float> {
    val tamFuente = (menorLado * FRACCION_BASE_TEXTO * deco.escala).coerceAtLeast(16f)
    val lineas = deco.texto.split('\n')
    val maxChars = lineas.maxOfOrNull { it.length }?.coerceAtLeast(1) ?: 1
    val mediaW = max(tamFuente * maxChars * 0.34f, 44f)
    val mediaH = max(tamFuente * lineas.size * 0.72f, 24f)
    return mediaW to mediaH
}

/** Envuelve un incremento angular al rango `[-180f, 180f]` para evitar saltos al girar. */
fun normalizarAnguloDelta(delta: Float): Float {
    var d = delta % 360f
    if (d > 180f) d -= 360f
    if (d < -180f) d += 360f
    return d
}

/** Indica si un centro normalizado cae dentro de la zona inferior de papelera. */
fun enZonaPapelera(centroNorm: Offset): Boolean =
    centroNorm.y >= 0.83f && centroNorm.x in 0.28f..0.72f

private fun colorFondoParaTexto(colorTexto: Int): Int {
    val r = AndroidColor.red(colorTexto) / 255f
    val g = AndroidColor.green(colorTexto) / 255f
    val b = AndroidColor.blue(colorTexto) / 255f
    val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
    return if (lum < 0.35f) 0xE6FFFFFF.toInt() else 0xB8000000.toInt()
}

private fun construirRutaSuavizada(
    puntos: List<Offset>,
    ancho: Float,
    alto: Float,
): Path = Path().apply {
    val p0 = normalizadoAPixel(puntos[0], ancho, alto)
    moveTo(p0.x, p0.y)
    if (puntos.size == 2) {
        val p1 = normalizadoAPixel(puntos[1], ancho, alto)
        lineTo(p1.x, p1.y)
    } else {
        var prev = p0
        for (i in 1 until puntos.lastIndex) {
            val cur = normalizadoAPixel(puntos[i], ancho, alto)
            quadTo(prev.x, prev.y, (prev.x + cur.x) / 2f, (prev.y + cur.y) / 2f)
            prev = cur
        }
        val ult = normalizadoAPixel(puntos.last(), ancho, alto)
        lineTo(ult.x, ult.y)
    }
}

private fun colorPromedioCelda(
    fuente: Bitmap,
    col: Int,
    fila: Int,
    bloquePx: Float,
    ancho: Float,
    alto: Float,
): Int {
    val x0 = (col * bloquePx) / ancho
    val x1 = min((col + 1) * bloquePx, ancho) / ancho
    val y0 = (fila * bloquePx) / alto
    val y1 = min((fila + 1) * bloquePx, alto) / alto
    val sxA = ((x0 + (x1 - x0) * 0.25f) * fuente.width).toInt().coerceIn(0, fuente.width - 1)
    val sxB = ((x0 + (x1 - x0) * 0.75f) * fuente.width).toInt().coerceIn(0, fuente.width - 1)
    val syA = ((y0 + (y1 - y0) * 0.25f) * fuente.height).toInt().coerceIn(0, fuente.height - 1)
    val syB = ((y0 + (y1 - y0) * 0.75f) * fuente.height).toInt().coerceIn(0, fuente.height - 1)
    val muestras = intArrayOf(
        fuente.getPixel(sxA, syA),
        fuente.getPixel(sxB, syA),
        fuente.getPixel(sxA, syB),
        fuente.getPixel(sxB, syB),
    )
    var r = 0
    var g = 0
    var b = 0
    for (c in muestras) {
        r += AndroidColor.red(c)
        g += AndroidColor.green(c)
        b += AndroidColor.blue(c)
    }
    return AndroidColor.rgb(r / 4, g / 4, b / 4)
}

private fun dibujarTrazoEnCanvas(
    canvas: AndroidCanvas,
    trazo: TrazoDeco,
    ancho: Float,
    alto: Float,
    fuenteSoft: Bitmap?,
) {
    if (trazo.puntos.isEmpty() || trazo.herramienta == HerramientaDibujo.BORRADOR) return
    val anchoPx = grosorAPixeles(trazo.grosor, ancho, alto)

    when (trazo.herramienta) {
        HerramientaDibujo.MOSAICO -> {
            val bloque = tamanoBloqueMosaicoPx(ancho, alto)
            val celdas = celdasMosaicoDeTrazo(trazo.puntos, trazo.grosor, ancho, alto)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            for ((col, fila) in celdas) {
                val left = col * bloque
                val top = fila * bloque
                val right = min((col + 1) * bloque, ancho)
                val bottom = min((fila + 1) * bloque, alto)
                paint.color = if (fuenteSoft != null) {
                    colorPromedioCelda(fuenteSoft, col, fila, bloque, ancho, alto)
                } else {
                    if ((col + fila) % 2 == 0) 0x66888888 else 0x66CCCCCC
                }
                canvas.drawRect(left, top, right, bottom, paint)
            }
        }
        HerramientaDibujo.RESALTADOR -> {
            val alpha = (AndroidColor.alpha(trazo.color) * 0.42f).roundToInt().coerceIn(20, 255)
            val colorResaltador = (trazo.color and 0x00FFFFFF) or (alpha shl 24)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colorResaltador
                strokeWidth = anchoPx
                strokeCap = Paint.Cap.BUTT
                strokeJoin = Paint.Join.BEVEL
            }
            if (trazo.puntos.size == 1) {
                paint.style = Paint.Style.FILL
                val p = normalizadoAPixel(trazo.puntos[0], ancho, alto)
                val mitad = anchoPx / 2f
                canvas.drawRect(p.x - mitad, p.y - mitad, p.x + mitad, p.y + mitad, paint)
            } else {
                paint.style = Paint.Style.STROKE
                canvas.drawPath(construirRutaSuavizada(trazo.puntos, ancho, alto), paint)
            }
        }
        HerramientaDibujo.PLUMA -> {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = trazo.color
                strokeWidth = anchoPx
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            if (trazo.puntos.size == 1) {
                paint.style = Paint.Style.FILL
                val p = normalizadoAPixel(trazo.puntos[0], ancho, alto)
                canvas.drawCircle(p.x, p.y, anchoPx / 2f, paint)
            } else {
                paint.style = Paint.Style.STROKE
                canvas.drawPath(construirRutaSuavizada(trazo.puntos, ancho, alto), paint)
            }
        }
        HerramientaDibujo.BORRADOR -> Unit
    }
}

private fun dibujarStickerEnCanvas(
    canvas: AndroidCanvas,
    sticker: StickerDeco,
    ancho: Float,
    alto: Float,
) {
    val menor = min(ancho, alto)
    val tamPx = (menor * FRACCION_BASE_STICKER * sticker.escala).coerceAtLeast(16f)
    val cx = sticker.centro.x * ancho
    val cy = sticker.centro.y * alto
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = tamPx
        textAlign = Paint.Align.CENTER
    }
    val fm = paint.fontMetrics
    val baselineY = -(fm.ascent + fm.descent) / 2f
    canvas.save()
    canvas.translate(cx, cy)
    canvas.rotate(sticker.rotacion)
    canvas.drawText(sticker.emoji, 0f, baselineY, paint)
    canvas.restore()
}

private fun dibujarTextoEnCanvas(
    canvas: AndroidCanvas,
    deco: TextoDeco,
    ancho: Float,
    alto: Float,
) {
    if (deco.texto.isEmpty()) return
    val menor = min(ancho, alto)
    val tamPx = (menor * FRACCION_BASE_TEXTO * deco.escala).coerceAtLeast(14f)
    val cx = deco.centro.x * ancho
    val cy = deco.centro.y * alto

    val paintTexto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = deco.color
        textSize = tamPx
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    val lineas = deco.texto.split('\n')
    val fm = paintTexto.fontMetrics
    val altoLinea = (fm.descent - fm.ascent) * 1.12f
    val anchoMax = lineas.maxOfOrNull { paintTexto.measureText(it) } ?: 0f
    val altoTotal = altoLinea * lineas.size

    canvas.save()
    canvas.translate(cx, cy)
    canvas.rotate(deco.rotacion)

    if (deco.conFondo) {
        val padX = tamPx * 0.42f
        val padY = tamPx * 0.24f
        val radio = tamPx * 0.28f
        val paintFondo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorFondoParaTexto(deco.color)
            style = Paint.Style.FILL
        }
        val rect = RectF(
            -anchoMax / 2f - padX,
            -altoTotal / 2f - padY,
            anchoMax / 2f + padX,
            altoTotal / 2f + padY,
        )
        canvas.drawRoundRect(rect, radio, radio, paintFondo)
    }

    var y = -altoTotal / 2f - fm.ascent + (altoLinea - (fm.descent - fm.ascent)) / 2f
    for (linea in lineas) {
        canvas.drawText(linea, 0f, y, paintTexto)
        y += altoLinea
    }
    canvas.restore()
}

private fun dibujarListaEnCanvas(
    canvas: AndroidCanvas,
    decoraciones: List<Decoracion>,
    ancho: Float,
    alto: Float,
    fuenteSoft: Bitmap?,
) {
    for (deco in decoraciones) {
        when (deco) {
            is TrazoDeco -> dibujarTrazoEnCanvas(canvas, deco, ancho, alto, fuenteSoft)
            is StickerDeco -> dibujarStickerEnCanvas(canvas, deco, ancho, alto)
            is TextoDeco -> dibujarTextoEnCanvas(canvas, deco, ancho, alto)
        }
    }
}

/** Dibuja en un Canvas de ancho x alto (exportación de foto). [fuente] para el mosaico. */
fun dibujarDecoraciones(
    canvas: AndroidCanvas,
    decoraciones: List<Decoracion>,
    ancho: Int,
    alto: Int,
    fuente: Bitmap?,
) {
    if (ancho <= 0 || alto <= 0 || decoraciones.isEmpty()) return
    val usaMosaico = decoraciones.any { it is TrazoDeco && it.herramienta == HerramientaDibujo.MOSAICO }
    var copiaSoft: Bitmap? = null
    val fuenteSoft = if (usaMosaico && fuente != null) {
        if (android.os.Build.VERSION.SDK_INT >= 26 && fuente.config == Bitmap.Config.HARDWARE) {
            fuente.copy(Bitmap.Config.ARGB_8888, false).also { copiaSoft = it }
        } else {
            fuente
        }
    } else {
        null
    }
    try {
        dibujarListaEnCanvas(canvas, decoraciones, ancho.toFloat(), alto.toFloat(), fuenteSoft)
    } finally {
        copiaSoft?.recycle()
    }
}

/** Bitmap transparente con las decoraciones (superposición de video; el mosaico se ignora). */
fun bitmapDecoraciones(
    decoraciones: List<Decoracion>,
    ancho: Int,
    alto: Int,
): Bitmap {
    val w = ancho.coerceAtLeast(1)
    val h = alto.coerceAtLeast(1)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val visibles = decoraciones.filterNot { it is TrazoDeco && it.herramienta == HerramientaDibujo.MOSAICO }
    if (visibles.isNotEmpty()) {
        dibujarDecoraciones(AndroidCanvas(bmp), visibles, w, h, fuente = null)
    }
    return bmp
}

/**
 * Capa que se pone encima del área exacta de la imagen: dibuja las decoraciones y, en modo edición,
 * captura gestos (trazar, mover/escalar/rotar con dos dedos, tocar texto para editar).
 */
@Composable
fun CapaDecoraciones(
    decoraciones: List<Decoracion>,
    alCambiar: (List<Decoracion>) -> Unit,
    modo: ModoDecoracion?,
    herramienta: HerramientaDibujo,
    color: Int,
    grosor: Float,
    fuenteMosaico: Bitmap?,
    modifier: Modifier = Modifier,
) {
    val decoracionesActual by rememberUpdatedState(decoraciones)
    val alCambiarActual by rememberUpdatedState(alCambiar)
    val modoActual by rememberUpdatedState(modo)
    val herramientaActual by rememberUpdatedState(herramienta)
    val colorActual by rememberUpdatedState(color)
    val grosorActual by rememberUpdatedState(grosor)

    val fuenteSoft = remember(fuenteMosaico) {
        if (android.os.Build.VERSION.SDK_INT >= 26 && fuenteMosaico != null && fuenteMosaico.config == Bitmap.Config.HARDWARE) {
            fuenteMosaico.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            fuenteMosaico
        }
    }

    var puntosEnCurso by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var idActiva by remember { mutableStateOf<Long?>(null) }
    var arrastrandoMovible by remember { mutableStateOf(false) }
    var sobrePapelera by remember { mutableStateOf(false) }
    var textoEditando by remember { mutableStateOf<TextoDeco?>(null) }

    LaunchedEffect(modo) {
        if (modo != ModoDecoracion.DIBUJAR) {
            puntosEnCurso = emptyList()
        }
        if (modo != ModoDecoracion.STICKERS && modo != ModoDecoracion.TEXTO) {
            idActiva = null
            arrastrandoMovible = false
            sobrePapelera = false
        }
    }

    val modifierGestos = when (modo) {
        null -> Modifier
        ModoDecoracion.DIBUJAR -> Modifier.pointerInput(ModoDecoracion.DIBUJAR) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                val p0 = pixelANormalizado(down.position, w, h)
                down.consume()

                if (herramientaActual == HerramientaDibujo.BORRADOR) {
                    val trasBorrar = borrarTrazosEnPunto(decoracionesActual, p0, w, h)
                    if (trasBorrar != decoracionesActual) alCambiarActual(trasBorrar)
                } else {
                    puntosEnCurso = listOf(p0)
                }

                var ultimoPx = down.position
                while (true) {
                    val event = awaitPointerEvent()
                    val cambio = event.changes.firstOrNull { it.id == down.id }
                        ?: event.changes.firstOrNull()
                        ?: break
                    if (!cambio.pressed) break
                    cambio.consume()
                    val pNorm = pixelANormalizado(cambio.position, w, h)
                    if (herramientaActual == HerramientaDibujo.BORRADOR) {
                        val trasBorrar = borrarTrazosEnPunto(decoracionesActual, pNorm, w, h)
                        if (trasBorrar != decoracionesActual) alCambiarActual(trasBorrar)
                    } else if (hypot(cambio.position.x - ultimoPx.x, cambio.position.y - ultimoPx.y) >= 1.5f) {
                        puntosEnCurso = puntosEnCurso + pNorm
                        ultimoPx = cambio.position
                    }
                }

                if (herramientaActual != HerramientaDibujo.BORRADOR && puntosEnCurso.isNotEmpty()) {
                    val nuevoTrazo = TrazoDeco(
                        id = siguienteIdDecoracion(decoracionesActual),
                        herramienta = herramientaActual,
                        color = colorActual,
                        grosor = grosorActual,
                        puntos = puntosEnCurso,
                    )
                    alCambiarActual(agregarDecoracion(decoracionesActual, nuevoTrazo))
                }
                puntosEnCurso = emptyList()
            }
        }
        ModoDecoracion.STICKERS, ModoDecoracion.TEXTO -> Modifier.pointerInput(modo) {
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                val hit = buscarDecoracionMovibleEnPunto(
                    decoracionesActual,
                    pixelANormalizado(down.position, w, h),
                    w,
                    h,
                )
                if (hit == null) {
                    idActiva = null
                    return@awaitEachGesture
                }
                down.consume()
                idActiva = hit.id
                arrastrandoMovible = false
                sobrePapelera = false

                var movido = false
                var distAcumulada = 0f
                var cantidadAnterior = 1
                var centroAnterior = down.position
                var spanAnterior: Float? = null
                var anguloAnterior: Float? = null

                while (true) {
                    val event = awaitPointerEvent()
                    val activos = event.changes.filter { it.pressed }
                    if (activos.isEmpty()) break
                    activos.forEach { it.consume() }

                    val centroActual = Offset(
                        activos.sumOf { it.position.x.toDouble() }.toFloat() / activos.size,
                        activos.sumOf { it.position.y.toDouble() }.toFloat() / activos.size,
                    )
                    val spanActual: Float?
                    val anguloActual: Float?
                    if (activos.size >= 2) {
                        val a = activos[0].position
                        val b = activos[1].position
                        spanActual = hypot(b.x - a.x, b.y - a.y)
                        anguloActual = (atan2(b.y - a.y, b.x - a.x) * 180.0 / PI).toFloat()
                    } else {
                        spanActual = null
                        anguloActual = null
                    }

                    if (activos.size != cantidadAnterior) {
                        cantidadAnterior = activos.size
                        centroAnterior = centroActual
                        spanAnterior = spanActual
                        anguloAnterior = anguloActual
                        continue
                    }

                    val dxPx = centroActual.x - centroAnterior.x
                    val dyPx = centroActual.y - centroAnterior.y
                    distAcumulada += hypot(dxPx, dyPx)

                    val factorEscala = if (spanAnterior != null && spanActual != null && spanAnterior > 12f) {
                        (spanActual / spanAnterior).coerceIn(0.75f, 1.35f)
                    } else {
                        1f
                    }
                    val deltaRot = if (anguloAnterior != null && anguloActual != null) {
                        normalizarAnguloDelta(anguloActual - anguloAnterior)
                    } else {
                        0f
                    }

                    if (distAcumulada > slop || abs(factorEscala - 1f) > 0.01f || abs(deltaRot) > 0.5f) {
                        movido = true
                    }

                    val actual = decoracionesActual.firstOrNull { it.id == hit.id }
                    if (actual != null && movido) {
                        val actualizado: Decoracion = when (actual) {
                            is StickerDeco -> {
                                val nuevoCentro = Offset(
                                    (actual.centro.x + dxPx / w).coerceIn(0f, 1f),
                                    (actual.centro.y + dyPx / h).coerceIn(0f, 1f),
                                )
                                actual.copy(
                                    centro = nuevoCentro,
                                    escala = (actual.escala * factorEscala).coerceIn(0.3f, 5f),
                                    rotacion = actual.rotacion + deltaRot,
                                )
                            }
                            is TextoDeco -> {
                                val nuevoCentro = Offset(
                                    (actual.centro.x + dxPx / w).coerceIn(0f, 1f),
                                    (actual.centro.y + dyPx / h).coerceIn(0f, 1f),
                                )
                                actual.copy(
                                    centro = nuevoCentro,
                                    escala = (actual.escala * factorEscala).coerceIn(0.3f, 5f),
                                    rotacion = actual.rotacion + deltaRot,
                                )
                            }
                            is TrazoDeco -> actual
                        }
                        alCambiarActual(actualizarDecoracion(decoracionesActual, actualizado))
                        val centroMovido = when (actualizado) {
                            is StickerDeco -> actualizado.centro
                            is TextoDeco -> actualizado.centro
                            is TrazoDeco -> Offset.Zero
                        }
                        arrastrandoMovible = true
                        sobrePapelera = enZonaPapelera(centroMovido)
                    }

                    centroAnterior = centroActual
                    spanAnterior = spanActual
                    anguloAnterior = anguloActual
                }

                if (sobrePapelera) {
                    alCambiarActual(eliminarDecoracion(decoracionesActual, hit.id))
                    idActiva = null
                } else if (!movido && hit is TextoDeco && modoActual != null) {
                    val vigente = decoracionesActual.firstOrNull { it.id == hit.id } as? TextoDeco ?: hit
                    textoEditando = vigente
                }
                arrastrandoMovible = false
                sobrePapelera = false
            }
        }
    }

    Box(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(modifierGestos),
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val listaRender = if (puntosEnCurso.isNotEmpty() && herramienta != HerramientaDibujo.BORRADOR) {
                decoraciones + TrazoDeco(
                    id = -1L,
                    herramienta = herramienta,
                    color = color,
                    grosor = grosor,
                    puntos = puntosEnCurso,
                )
            } else {
                decoraciones
            }
            dibujarListaEnCanvas(drawContext.canvas.nativeCanvas, listaRender, w, h, fuenteSoft)

            val seleccion = idActiva?.let { id -> decoraciones.firstOrNull { it.id == id } }
            if (seleccion != null && (modo == ModoDecoracion.STICKERS || modo == ModoDecoracion.TEXTO)) {
                val menor = min(w, h)
                val (centroNorm, mediaW, mediaH) = when (seleccion) {
                    is StickerDeco -> {
                        val r = (menor * FRACCION_BASE_STICKER * seleccion.escala * 0.6f).coerceAtLeast(24f)
                        Triple(seleccion.centro, r, r)
                    }
                    is TextoDeco -> {
                        val (mw, mh) = semiDimensionesTextoPx(seleccion, menor)
                        Triple(seleccion.centro, mw + 16f, mh + 12f)
                    }
                    is TrazoDeco -> Triple(Offset.Zero, 0f, 0f)
                }
                if (mediaW > 0f) {
                    val c = normalizadoAPixel(centroNorm, w, h)
                    drawRoundRect(
                        color = AMARILLO_ACTIVO_DECO.copy(alpha = 0.85f),
                        topLeft = Offset(c.x - mediaW, c.y - mediaH),
                        size = Size(mediaW * 2f, mediaH * 2f),
                        cornerRadius = CornerRadius(12f, 12f),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }
        }

        if (arrastrandoMovible) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 18.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (sobrePapelera) Color(0xFFD32F2F) else Color(0xCC1E1E1E))
                    .border(
                        width = 1.5.dp,
                        color = if (sobrePapelera) Color.White else Color.White.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(24.dp),
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        IconosDeco.Papelera,
                        contentDescription = "Eliminar decoración",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = if (sobrePapelera) "Suelta para eliminar" else "Arrastra aquí para eliminar",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }

    val editando = textoEditando
    if (editando != null) {
        DialogoEditorTexto(
            textoInicial = editando.texto,
            colorInicial = editando.color,
            conFondoInicial = editando.conFondo,
            alCancelar = { textoEditando = null },
            alConfirmar = { nuevoTexto, nuevoColor, nuevoConFondo ->
                val limpio = nuevoTexto.trim()
                if (limpio.isEmpty()) {
                    alCambiar(eliminarDecoracion(decoraciones, editando.id))
                    idActiva = null
                } else {
                    alCambiar(
                        actualizarDecoracion(
                            decoraciones,
                            editando.copy(texto = limpio, color = nuevoColor, conFondo = nuevoConFondo),
                        ),
                    )
                }
                textoEditando = null
            },
        )
    }
}

/**
 * Panel inferior de la pestaña Decoraciones (subpestañas Dibujar/Stickers/Texto, píldora de herramientas,
 * colores, deshacer/rehacer del dibujo, cuadrícula de stickers, entrada de texto). [conMosaico]=false en video.
 */
@Composable
fun PanelDecoraciones(
    modo: ModoDecoracion,
    alModo: (ModoDecoracion) -> Unit,
    herramienta: HerramientaDibujo,
    alHerramienta: (HerramientaDibujo) -> Unit,
    color: Int,
    alColor: (Int) -> Unit,
    grosor: Float,
    alGrosor: (Float) -> Unit,
    puedeDeshacer: Boolean,
    puedeRehacer: Boolean,
    alDeshacer: () -> Unit,
    alRehacer: () -> Unit,
    alAgregarSticker: (String) -> Unit,
    alAgregarTexto: (String) -> Unit,
    conMosaico: Boolean,
) {
    var mostrarGrosor by remember { mutableStateOf(false) }
    var mostrarEditorTexto by remember { mutableStateOf(false) }
    var conFondoNuevoTexto by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (modo) {
            ModoDecoracion.DIBUJAR -> {
                if (mostrarGrosor) {
                    TarjetaGrosorDibujo(
                        grosor = grosor,
                        color = Color(color),
                        esMosaicoOBorrador = herramienta == HerramientaDibujo.MOSAICO || herramienta == HerramientaDibujo.BORRADOR,
                        alGrosor = alGrosor,
                    )
                }

                FilaColoresDecoracion(
                    colorActivo = color,
                    alColor = alColor,
                )

                PildoraHerramientasDibujo(
                    herramienta = herramienta,
                    colorActivo = Color(color),
                    conMosaico = conMosaico,
                    puedeDeshacer = puedeDeshacer,
                    puedeRehacer = puedeRehacer,
                    alTocarHerramienta = { elegida ->
                        if (elegida == herramienta) {
                            mostrarGrosor = !mostrarGrosor
                        } else {
                            alHerramienta(elegida)
                            mostrarGrosor = false
                        }
                    },
                    alDeshacer = alDeshacer,
                    alRehacer = alRehacer,
                )
            }
            ModoDecoracion.STICKERS -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = FONDO_TARJETA_DECO,
                ) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(6),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(156.dp),
                        contentPadding = PaddingValues(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(EMOJIS_DECORACION) { emoji ->
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { alAgregarSticker(emoji) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(text = emoji, fontSize = 24.sp)
                            }
                        }
                    }
                }
            }
            ModoDecoracion.TEXTO -> {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = FONDO_TARJETA_DECO,
                ) {
                    Row(
                        modifier = Modifier
                            .clickable { mostrarEditorTexto = true }
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            IconosDeco.Texto,
                            contentDescription = "Agregar texto",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Agregar texto",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        // Subpestañas: Dibujar / Stickers / Texto (activa en amarillo 0xFFFFC107).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SubpestanaDeco("Dibujar", modo == ModoDecoracion.DIBUJAR) {
                mostrarGrosor = false
                alModo(ModoDecoracion.DIBUJAR)
            }
            SubpestanaDeco("Stickers", modo == ModoDecoracion.STICKERS) {
                mostrarGrosor = false
                alModo(ModoDecoracion.STICKERS)
            }
            SubpestanaDeco("Texto", modo == ModoDecoracion.TEXTO) {
                mostrarGrosor = false
                alModo(ModoDecoracion.TEXTO)
            }
        }
    }

    if (mostrarEditorTexto) {
        DialogoEditorTexto(
            textoInicial = "",
            colorInicial = color,
            conFondoInicial = conFondoNuevoTexto,
            alCancelar = { mostrarEditorTexto = false },
            alConfirmar = { texto, colorElegido, conFondoElegido ->
                alColor(colorElegido)
                conFondoNuevoTexto = conFondoElegido
                val limpio = texto.trim()
                if (limpio.isNotEmpty()) alAgregarTexto(limpio)
                mostrarEditorTexto = false
            },
        )
    }
}

@Composable
private fun SubpestanaDeco(
    etiqueta: String,
    activa: Boolean,
    alClic: () -> Unit,
) {
    Text(
        text = etiqueta,
        color = if (activa) AMARILLO_ACTIVO_DECO else Color.White.copy(alpha = 0.78f),
        fontSize = 14.sp,
        fontWeight = if (activa) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = alClic)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun PildoraHerramientasDibujo(
    herramienta: HerramientaDibujo,
    colorActivo: Color,
    conMosaico: Boolean,
    puedeDeshacer: Boolean,
    puedeRehacer: Boolean,
    alTocarHerramienta: (HerramientaDibujo) -> Unit,
    alDeshacer: () -> Unit,
    alRehacer: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(30.dp),
        color = FONDO_TARJETA_DECO,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BotonHerramientaPill(
                seleccionada = herramienta == HerramientaDibujo.PLUMA,
                alClic = { alTocarHerramienta(HerramientaDibujo.PLUMA) },
            ) {
                IconoPlumaBasica(colorTrazo = colorActivo)
            }
            BotonHerramientaPill(
                seleccionada = herramienta == HerramientaDibujo.RESALTADOR,
                alClic = { alTocarHerramienta(HerramientaDibujo.RESALTADOR) },
            ) {
                IconoResaltador(colorTrazo = colorActivo)
            }
            if (conMosaico) {
                BotonHerramientaPill(
                    seleccionada = herramienta == HerramientaDibujo.MOSAICO,
                    alClic = { alTocarHerramienta(HerramientaDibujo.MOSAICO) },
                ) {
                    IconoMosaico()
                }
            }
            BotonHerramientaPill(
                seleccionada = herramienta == HerramientaDibujo.BORRADOR,
                alClic = { alTocarHerramienta(HerramientaDibujo.BORRADOR) },
            ) {
                IconoBorrador()
            }

            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(22.dp)
                    .background(Color.White.copy(alpha = 0.22f)),
            )
            Spacer(modifier = Modifier.width(2.dp))

            IconButton(
                onClick = alDeshacer,
                enabled = puedeDeshacer,
                modifier = Modifier.size(38.dp),
            ) {
                Icon(
                    Iconos.Deshacer,
                    contentDescription = "Deshacer dibujo",
                    tint = Color.White.copy(alpha = if (puedeDeshacer) 1f else 0.3f),
                    modifier = Modifier.size(21.dp),
                )
            }
            IconButton(
                onClick = alRehacer,
                enabled = puedeRehacer,
                modifier = Modifier.size(38.dp),
            ) {
                Icon(
                    IconosDeco.Rehacer,
                    contentDescription = "Rehacer dibujo",
                    tint = Color.White.copy(alpha = if (puedeRehacer) 1f else 0.3f),
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}

@Composable
private fun BotonHerramientaPill(
    seleccionada: Boolean,
    alClic: () -> Unit,
    contenido: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (seleccionada) FONDO_HERRAMIENTA_ACTIVA_DECO else Color.Transparent)
            .clickable(onClick = alClic),
        contentAlignment = Alignment.Center,
    ) {
        contenido()
    }
}

@Composable
private fun IconoPlumaBasica(colorTrazo: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val cuerpo = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.20f, h * 0.80f)
            lineTo(w * 0.26f, h * 0.56f)
            lineTo(w * 0.68f, h * 0.14f)
            lineTo(w * 0.86f, h * 0.32f)
            lineTo(w * 0.44f, h * 0.74f)
            close()
        }
        drawPath(cuerpo, color = colorTrazo)
        drawPath(cuerpo, color = Color.White, style = Stroke(width = 1.6.dp.toPx()))
        drawLine(Color.White, Offset(w * 0.56f, h * 0.26f), Offset(w * 0.74f, h * 0.44f), 1.4.dp.toPx())
    }
}

@Composable
private fun IconoResaltador(colorTrazo: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val cuerpo = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.18f, h * 0.78f)
            lineTo(w * 0.26f, h * 0.58f)
            lineTo(w * 0.66f, h * 0.18f)
            lineTo(w * 0.84f, h * 0.36f)
            lineTo(w * 0.44f, h * 0.76f)
            close()
        }
        drawPath(cuerpo, color = colorTrazo.copy(alpha = 0.78f))
        drawPath(cuerpo, color = Color.White, style = Stroke(width = 1.6.dp.toPx()))
        drawLine(Color.White, Offset(w * 0.16f, h * 0.82f), Offset(w * 0.36f, h * 0.82f), 2.dp.toPx(), cap = StrokeCap.Butt)
    }
}

@Composable
private fun IconoMosaico() {
    Canvas(modifier = Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val cuerpo = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.22f, h * 0.78f)
            lineTo(w * 0.26f, h * 0.56f)
            lineTo(w * 0.68f, h * 0.14f)
            lineTo(w * 0.86f, h * 0.32f)
            lineTo(w * 0.44f, h * 0.74f)
            close()
        }
        drawPath(cuerpo, color = Color.White.copy(alpha = 0.2f))
        drawPath(cuerpo, color = Color.White, style = Stroke(width = 1.6.dp.toPx()))
        val tam = w * 0.14f
        drawRect(Color.White, Offset(w * 0.44f, h * 0.40f), Size(tam, tam))
        drawRect(Color.White, Offset(w * 0.58f, h * 0.54f), Size(tam, tam))
        drawRect(Color.White.copy(alpha = 0.45f), Offset(w * 0.58f, h * 0.40f), Size(tam, tam))
    }
}

@Composable
private fun IconoBorrador() {
    Canvas(modifier = Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val mitadInf = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.20f, h * 0.68f)
            lineTo(w * 0.42f, h * 0.46f)
            lineTo(w * 0.62f, h * 0.66f)
            lineTo(w * 0.42f, h * 0.84f)
            lineTo(w * 0.26f, h * 0.84f)
            close()
        }
        val completo = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.20f, h * 0.68f)
            lineTo(w * 0.64f, h * 0.24f)
            lineTo(w * 0.84f, h * 0.44f)
            lineTo(w * 0.42f, h * 0.84f)
            lineTo(w * 0.26f, h * 0.84f)
            close()
        }
        drawPath(mitadInf, color = Color.White)
        drawPath(completo, color = Color.White, style = Stroke(width = 1.6.dp.toPx()))
    }
}

@Composable
private fun FilaColoresDecoracion(
    colorActivo: Int,
    alColor: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        COLORES_DECORACION.forEach { argb ->
            val seleccionado = argb == colorActivo
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(
                        width = if (seleccionado) 3.dp else 1.dp,
                        color = if (seleccionado) AMARILLO_ACTIVO_DECO else Color.White.copy(alpha = 0.45f),
                        shape = CircleShape,
                    )
                    .clickable { alColor(argb) },
            )
        }
    }
}

@Composable
private fun TarjetaGrosorDibujo(
    grosor: Float,
    color: Color,
    esMosaicoOBorrador: Boolean,
    alGrosor: (Float) -> Unit,
) {
    val grosorActual by rememberUpdatedState(grosor)
    val rango = GROSOR_MAX_DECO - GROSOR_MIN_DECO

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = FONDO_TARJETA_DECO,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val frac = ((grosor - GROSOR_MIN_DECO) / rango).coerceIn(0f, 1f)
            val radioPunto = (4.dp + 10.dp * frac)
            Box(
                modifier = Modifier.size(28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(radioPunto * 2f)
                        .clip(CircleShape)
                        .background(if (esMosaicoOBorrador) Color.White else color)
                        .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape),
                )
            }

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { pos ->
                            val pad = 10.dp.toPx()
                            val util = (size.width.toFloat() - 2 * pad).coerceAtLeast(1f)
                            val f = ((pos.x - pad) / util).coerceIn(0f, 1f)
                            alGrosor(GROSOR_MIN_DECO + f * rango)
                        }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { cambio, _ ->
                            cambio.consume()
                            val pad = 10.dp.toPx()
                            val util = (size.width.toFloat() - 2 * pad).coerceAtLeast(1f)
                            val f = ((cambio.position.x - pad) / util).coerceIn(0f, 1f)
                            alGrosor(GROSOR_MIN_DECO + f * rango)
                        }
                    },
            ) {
                val pad = 10.dp.toPx()
                val util = (size.width - 2 * pad).coerceAtLeast(1f)
                val cy = size.height / 2f
                val f = ((grosorActual - GROSOR_MIN_DECO) / rango).coerceIn(0f, 1f)
                val xPulgar = pad + f * util

                drawLine(
                    Color.White.copy(alpha = 0.25f),
                    Offset(pad, cy),
                    Offset(pad + util, cy),
                    3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawLine(
                    AMARILLO_ACTIVO_DECO,
                    Offset(pad, cy),
                    Offset(xPulgar, cy),
                    3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawCircle(Color.White, 8.dp.toPx(), Offset(xPulgar, cy))
                drawCircle(AMARILLO_ACTIVO_DECO, 4.dp.toPx(), Offset(xPulgar, cy))
            }
        }
    }
}

@Composable
private fun DialogoEditorTexto(
    textoInicial: String,
    colorInicial: Int,
    conFondoInicial: Boolean,
    alCancelar: () -> Unit,
    alConfirmar: (texto: String, color: Int, conFondo: Boolean) -> Unit,
) {
    var textState by remember { mutableStateOf(textoInicial) }
    var colorElegido by remember { mutableIntStateOf(colorInicial) }
    var conFondo by remember { mutableStateOf(conFondoInicial) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Dialog(
        onDismissRequest = alCancelar,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xEB000000))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = alCancelar) {
                    Text("Cancelar", color = Color.White, fontSize = 15.sp)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (conFondo) AMARILLO_ACTIVO_DECO else FONDO_TARJETA_DECO)
                        .clickable { conFondo = !conFondo }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "Fondo",
                        color = if (conFondo) Color.Black else Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                TextButton(onClick = { alConfirmar(textState, colorElegido, conFondo) }) {
                    Text(
                        "Listo",
                        color = AMARILLO_ACTIVO_DECO,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                val fondoCaja = if (conFondo) Color(colorFondoParaTexto(colorElegido)) else Color.Transparent
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(fondoCaja)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (textState.isEmpty()) {
                        Text(
                            text = "Escribe aquí",
                            color = Color(colorElegido).copy(alpha = 0.45f),
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                    }
                    BasicTextField(
                        value = textState,
                        onValueChange = { textState = it },
                        modifier = Modifier
                            .width(IntrinsicSize.Min)
                            .widthIn(min = 140.dp)
                            .focusRequester(focusRequester),
                        textStyle = TextStyle(
                            color = Color(colorElegido),
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        ),
                        cursorBrush = SolidColor(AMARILLO_ACTIVO_DECO),
                    )
                }
            }

            Box(modifier = Modifier.padding(bottom = 12.dp)) {
                FilaColoresDecoracion(
                    colorActivo = colorElegido,
                    alColor = { colorElegido = it },
                )
            }
        }
    }
}
