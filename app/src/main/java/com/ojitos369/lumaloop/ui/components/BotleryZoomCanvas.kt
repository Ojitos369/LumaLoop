package com.ojitos369.lumaloop.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import coil.Coil
import coil.request.ImageRequest
import coil.size.Scale
import com.ojitos369.lumaloop.ui.screens.MediaItem
import com.ojitos369.lumaloop.ui.utils.VideoThumbnailLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/** Escalera de columnas del zoom continuo (los niveles se encadenan en un mismo gesto). */
val BotleryColumnLevels = listOf(2, 3, 4, 5, 6)

/**
 * Geometría de un nivel por aritmética, igual que `LazyVerticalGrid(Fixed(cols))` con `spacedBy(sep)` y celdas
 * de proporción [ratio] (ancho/alto): ancho entero por casilla, el sobrante a las primeras; la fila mide lo que
 * su casilla más ancha. Coordenadas `top` de contenido (sin relleno superior).
 */
internal class BotleryRejilla(val cols: Int, anchoUtil: Int, val sep: Int, val padIzq: Int, ratio: Float, val n: Int) {
    val anchos = IntArray(cols)
    val xs = IntArray(cols)
    val rowH: Int
    val filas: Int = if (n == 0) 0 else (n + cols - 1) / cols
    val paso: Int
    val altoContenido: Int

    init {
        val util = (anchoUtil - sep * (cols - 1)).coerceAtLeast(cols)
        val base = util / cols
        val resto = util % cols
        var x = padIzq
        for (j in 0 until cols) {
            anchos[j] = base + if (j < resto) 1 else 0
            xs[j] = x
            x += anchos[j] + sep
        }
        rowH = (anchos[0] / ratio).roundToInt().coerceAtLeast(1)
        paso = rowH + sep
        altoContenido = if (filas == 0) 0 else filas * rowH + (filas - 1) * sep
    }

    fun top(i: Int): Int = (i / cols) * paso
    fun filaEn(y: Float): Int = if (filas == 0) 0 else (y / paso).toInt().coerceIn(0, filas - 1)
    fun colEn(x: Float): Int { var c = 0; for (j in 0 until cols) if (xs[j] <= x) c = j; return c }
    fun desplazamientoMax(altoVisor: Int, padSup: Int, padInf: Int): Float =
        (altoContenido + padSup + padInf - altoVisor).coerceAtLeast(0).toFloat()

    /** (índice, desplazamiento) para `requestScrollToItem` que deja el contenido en [s]. */
    fun posicionPara(s: Float): Pair<Int, Int> {
        if (filas == 0) return 0 to 0
        val f = filaEn(s)
        return f * cols to (s - f * paso).toInt().coerceAtLeast(0)
    }
}

/**
 * Caché de miniaturas como [ImageBitmap] (LRU por bytes) cargadas con Coil 2 (imágenes) o
 * [VideoThumbnailLoader] (videos). El lienzo solo LEE de aquí (síncrono); lo que falta queda en [faltantes]
 * y un efecto de la cuadrícula lo pide mientras el lienzo está visible. [version] cambia al llegar una nueva.
 */
internal class BotleryBitmaps(private val context: Context) {
    private val cache = object : LruCache<Uri, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: Uri, value: ImageBitmap): Int = value.asAndroidBitmap().byteCount
    }
    val faltantes = LinkedHashMap<Uri, MediaItem>()
    private val enCurso = HashSet<Uri>()
    private val fallidos = HashSet<Uri>()
    var version by mutableIntStateOf(0)

    fun peek(uri: Uri): ImageBitmap? = cache.get(uri)

    /** Lectura síncrona para el dibujo; si no está, la deja en [faltantes] (una vez). */
    fun de(item: MediaItem): ImageBitmap? {
        cache.get(item.uri)?.let { return it }
        if (item.uri !in enCurso && item.uri !in fallidos) faltantes[item.uri] = item
        return null
    }

    /** Devuelve la miniatura (de caché si ya tiene al menos ~75 % de [px]) o la carga. */
    suspend fun cargar(item: MediaItem, px: Int): ImageBitmap? {
        cache.get(item.uri)?.let { if (item.isVideo || it.width >= px * 3 / 4) return it }
        if (item.uri in fallidos) return cache.get(item.uri)
        enCurso.add(item.uri)
        try {
            val img = if (item.isVideo) {
                VideoThumbnailLoader.loadThumbnail(context, item.uri)?.let { reducir(it, px) }?.asImageBitmap()
            } else {
                val req = ImageRequest.Builder(context)
                    .data(item.uri)
                    .size(px, px)
                    .scale(Scale.FILL)
                    .allowHardware(false)
                    .build()
                val result = Coil.imageLoader(context).execute(req)
                (result.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
            }
            if (img == null) { fallidos.add(item.uri); return cache.get(item.uri) }
            cache.put(item.uri, img)
            version++
            return img
        } finally {
            enCurso.remove(item.uri)
        }
    }

    private fun reducir(b: Bitmap, px: Int): Bitmap {
        val s = px.toFloat() / maxOf(b.width, b.height)
        if (s >= 1f) return b
        return Bitmap.createScaledBitmap(b, (b.width * s).roundToInt().coerceAtLeast(1), (b.height * s).roundToInt().coerceAtLeast(1), true)
            .also { if (it !== b) b.recycle() }
    }
}

/** Recorte centrado del mapa de bits [w]x[h] con la proporción del destino (como `ContentScale.Crop`). */
internal fun botleryRecorte(w: Int, h: Int, dw: Float, dh: Float, src: Rect) {
    val rd = if (dh > 0f) dw / dh else 1f
    if (w.toFloat() / h > rd) {
        val cw = (h * rd).toInt().coerceIn(1, w); val d = (w - cw) / 2; src.set(d, 0, d + cw, h)
    } else {
        val ch = (w / rd).toInt().coerceIn(1, h); val d = (h - ch) / 2; src.set(0, d, w, d + ch)
    }
}

/** Pinta el nivel [r] en un lienzo nativo ya transformado; [y0] = posición en pantalla de la coordenada 0. */
internal fun botleryPintarNivel(
    lienzo: android.graphics.Canvas,
    r: BotleryRejilla,
    items: List<MediaItem>,
    y0: Float,
    desde: Float,
    hasta: Float,
    alfa: Int,
    bitmaps: BotleryBitmaps,
    marcador: Paint,
    pintura: Paint,
) {
    if (r.filas == 0) return
    marcador.alpha = alfa
    pintura.alpha = alfa
    val src = Rect()
    val dst = RectF()
    var f = r.filaEn(desde - y0)
    while (f < r.filas) {
        val top = y0 + f * r.paso
        if (top > hasta) break
        val ini = f * r.cols
        val fin = minOf(ini + r.cols, items.size)
        for (i in ini until fin) {
            val c = i - ini
            val x = r.xs[c].toFloat()
            dst.set(x, top, x + r.anchos[c], top + r.rowH)
            val b = bitmaps.de(items[i])?.asAndroidBitmap()
            if (b == null) {
                lienzo.drawRect(dst, marcador)
            } else {
                botleryRecorte(b.width, b.height, dst.width(), dst.height(), src)
                lienzo.drawBitmap(b, src, dst, pintura)
            }
        }
        f++
    }
}

/**
 * Zoom continuo con 2 dedos: [efectivo] son las columnas «fraccionarias» visibles, en cualquier punto de
 * [BotleryColumnLevels]. Durante el gesto no se compone nada: el lienzo pinta el nivel de más columnas
 * (opaco, debajo) y el de menos (fundido encima), cada uno escalado (columnas/efectivo) alrededor del
 * pivote. La cuadrícula real solo cambia al soltar (ya situada en el mismo desplazamiento) y el lienzo se
 * retira cuando ella pintó su primer cuadro.
 */
internal class BotleryZoom(columnas: Int, private val alcance: CoroutineScope) {
    var base by mutableIntStateOf(columnas)
    var efectivo by mutableFloatStateOf(columnas.toFloat())
    var pivote = Offset.Zero
    var activo by mutableStateOf(false)
    /** Lienzo visible (gesto, animación final y relevo hasta el primer cuadro de la cuadrícula real). */
    var lienzo by mutableStateOf(false)
    var tamano = IntSize.Zero
    var estadoBase: LazyGridState? = null
    var bitmaps: BotleryBitmaps? = null
    var reducido = false
    private var trabajo: Job? = null
    private var velLog = 0f
    private var tPrevio = 0L

    // Geometría (la fija la composición; no cambia durante el gesto).
    var items: List<MediaItem> = emptyList()
    var padSup = 0; var padInf = 0; var padIzq = 0; var padDer = 0; var sep = 1
    var ratio = 1f
    private val rejillas = HashMap<Int, BotleryRejilla>()
    private var claveRejillas: Any? = null
    private val desplazamientos = HashMap<Int, Float>()
    private var ancla = 0
    private var fraccion = 0f

    val ocupado: Boolean get() = activo || trabajo?.isActive == true

    fun rejilla(c: Int): BotleryRejilla {
        val clave = listOf(System.identityHashCode(items), items.size, tamano.width, padIzq, padDer, sep, ratio)
        if (clave != claveRejillas) { rejillas.clear(); claveRejillas = clave }
        return rejillas.getOrPut(c) { BotleryRejilla(c, tamano.width - padIzq - padDer, sep, padIzq, ratio, items.size) }
    }

    /** Desplazamiento de contenido actual de la cuadrícula real (en reposo). */
    fun scrollActual(estado: LazyGridState): Float {
        val r = rejilla(base)
        if (r.filas == 0) return 0f
        return (r.top(estado.firstVisibleItemIndex.coerceIn(0, items.size - 1)) + estado.firstVisibleItemScrollOffset).toFloat()
    }

    /** Índice de la celda bajo [p] (coordenadas del contenedor) en la cuadrícula real; -1 si no hay. */
    fun indiceEn(p: Offset, estado: LazyGridState): Int {
        val r = rejilla(base)
        if (r.filas == 0) return -1
        val y = p.y - padSup + scrollActual(estado)
        if (y < 0f || y > r.altoContenido) return -1
        val i = r.filaEn(y) * base + r.colEn(p.x)
        return if (i in items.indices) i else -1
    }

    /** Desplazamiento del nivel [c] con la celda ancla bajo el pivote en la misma fracción vertical. */
    fun desplazamiento(c: Int): Float = desplazamientos.getOrPut(c) {
        val r = rejilla(c)
        if (r.filas == 0 || ancla !in items.indices) return@getOrPut 0f
        val s = padSup + r.top(ancla) + fraccion * r.rowH - pivote.y
        s.coerceIn(0f, r.desplazamientoMax(tamano.height, padSup, padInf))
    }

    /** Niveles que rodean a [e]: (menos columnas, más columnas). */
    fun par(e: Float = efectivo): Pair<Int, Int> {
        val n = BotleryColumnLevels
        val hi = n.firstOrNull { it >= e - 1e-3f } ?: n.last()
        val lo = n.lastOrNull { it <= e + 1e-3f } ?: n.first()
        return lo to hi
    }

    /** Opacidad del nivel de menos columnas del par (el de más va opaco debajo). */
    fun alfaBajo(): Float {
        val (lo, hi) = par()
        if (lo == hi) return 1f
        return 1f - (ln(efectivo / lo) / ln(hi.toFloat() / lo)).coerceIn(0f, 1f)
    }

    /** Fija el ancla con la cuadrícula real en reposo: la celda bajo el pivote y su desplazamiento. */
    private fun anclar(estado: LazyGridState) {
        desplazamientos.clear()
        val r = rejilla(base)
        if (r.filas == 0) { ancla = 0; fraccion = 0f; desplazamientos[base] = 0f; return }
        val scroll = scrollActual(estado)
        desplazamientos[base] = scroll
        val cy = scroll + pivote.y - padSup
        ancla = (r.filaEn(cy) * base + r.colEn(pivote.x)).coerceAtMost(items.size - 1)
        fraccion = ((cy - r.top(ancla)) / r.rowH).coerceIn(0f, 1f)
    }

    fun iniciar(centro: Offset, caja: IntSize) {
        trabajo?.cancel()
        tamano = caja
        if (!activo) {
            if (!lienzo) {
                // Desde el reposo: ancla nueva. Si el lienzo seguía visible (relevo pendiente) se conserva el estado.
                pivote = centro
                estadoBase?.let { anclar(it) }
            }
            activo = true
            lienzo = true
        }
        velLog = 0f
        tPrevio = System.nanoTime()
    }

    fun mover(zoom: Float) {
        val n = BotleryColumnLevels
        efectivo = (efectivo / zoom).coerceIn(n.first().toFloat(), n.last().toFloat())
        val ahora = System.nanoTime()
        val dt = ((ahora - tPrevio) / 1e9f).coerceAtLeast(1e-3f)
        tPrevio = ahora
        velLog = 0.6f * velLog + 0.4f * (ln(1f / zoom) / dt)
    }

    /** Al soltar: sigue con la velocidad del gesto, sin rebote, hasta el nivel más cercano; luego el relevo. */
    fun soltar(estado: LazyGridState, alConfirmar: (Int) -> Unit) {
        val e0 = efectivo
        val v0 = if (System.nanoTime() - tPrevio > 80_000_000L) 0f else velLog
        val proyectado = e0 * exp((v0 * 0.12f).coerceIn(-0.6f, 0.6f))
        val destino = BotleryColumnLevels.minBy { abs(ln(it / proyectado)) }
        val lnD = ln(destino.toFloat())
        // Sin rebote: la velocidad que no apunta al destino se descarta y el valor no sale del tramo [e0, destino].
        val vIni = if (v0 * (lnD - ln(e0)) > 0f) v0 else 0f
        val bajo = minOf(e0, destino.toFloat())
        val alto = maxOf(e0, destino.toFloat())
        trabajo = alcance.launch {
            try {
                if (!reducido && e0 != destino.toFloat()) {
                    Animatable(ln(e0)).animateTo(
                        lnD,
                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                        initialVelocity = vIni,
                    ) { efectivo = exp(value).coerceIn(bajo, alto) }
                }
                efectivo = destino.toFloat()
                if (destino != base) {
                    // Relevo: la cuadrícula real salta al nivel nuevo, ya situada en el desplazamiento del ancla.
                    val rd = rejilla(destino)
                    val (indice, desp) = rd.posicionPara(desplazamiento(destino))
                    Snapshot.withMutableSnapshot {
                        estado.scrollToItem(indice, desp)
                        base = destino
                    }
                    alConfirmar(destino)
                }
                // Dos cuadros: el primero compone la cuadrícula real, el segundo la pinta; el lienzo se retira después.
                withFrameNanos { }
                withFrameNanos { }
                activo = false
            } finally {
                if (!activo) lienzo = false
            }
        }
    }

    private var columnasVistas = columnas

    /** Solo sigue a un cambio REAL del parámetro `columns`; el valor viejo que llega antes de confirmar no revierte el zoom. */
    fun sincronizar(columnas: Int) {
        if (columnas == columnasVistas) return
        columnasVistas = columnas
        if (!ocupado && columnas != base) {
            base = columnas
            efectivo = columnas.toFloat()
        }
    }
}
