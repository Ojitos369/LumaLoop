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

/** Nivel de proporción original: filas justificadas (como la galería de Galaxy). Cuenta como «2 columnas» en la escalera. */
const val NIVEL_PROPORCION = 2

/** Subcolumnas de la cuadrícula real en el nivel de proporción original (cada elemento ocupa un tramo de ellas). */
const val SUBCOLUMNAS = 120

/** Alto objetivo de una fila justificada, en fracción del ancho (medido en la galería de Samsung: entre 0,624 y 0,639). */
const val ALTO_OBJETIVO_FILA = 0.63f

/** Proporción ancho/alto de un elemento según MediaStore (sin abrir el archivo); 1 si falta. */
fun razonDe(item: MediaItem): Float {
    var w = item.width; var h = item.height
    if (item.orientation == 90 || item.orientation == 270) { val t = w; w = h; h = t }
    if (w <= 0 || h <= 0) return 1f
    return (w.toFloat() / h).coerceIn(0.25f, 4f)
}

/**
 * Filas justificadas de [razones] para un ancho [ancho] con separación [sep]: cada fila crece mientras su alto
 * se acerca más a [objetivo]. Devuelve, por fila, el final (exclusivo) y su alto; la última fila no se estira
 * por encima del objetivo (queda corta).
 */
fun filasJustificadas(razones: FloatArray, ancho: Float, sep: Float, objetivo: Float): List<Pair<Int, Float>> {
    val filas = ArrayList<Pair<Int, Float>>()
    var i = 0
    val n = razones.size
    while (i < n) {
        var suma = razones[i]
        var k = 1
        var alto = ancho / suma
        while (i + k < n) {
            val s2 = suma + razones[i + k]
            val a2 = (ancho - sep * k) / s2
            if (abs(a2 - objetivo) < abs(alto - objetivo)) { suma = s2; alto = a2; k++ } else break
        }
        if (i + k == n && alto > objetivo) alto = objetivo
        filas += (i + k) to alto
        i += k
    }
    return filas
}

/**
 * Geometría de un nivel por aritmética, igual que `LazyVerticalGrid(Fixed(cols))` con `spacedBy(sep)` y celdas
 * de proporción [ratio] (ancho/alto): ancho entero por casilla, el sobrante a las primeras; la fila mide lo que
 * su casilla más ancha. En [NIVEL_PROPORCION] la cuadrícula real es `Fixed(SUBCOLUMNAS)` sin separación
 * horizontal: cada elemento ocupa [spanDe] subcolumnas y lleva la separación como relleno final
 * ([finDeFila] = sin relleno), y las filas se justifican con la proporción real de cada medio.
 * Coordenadas `top` de contenido (sin relleno superior).
 */
internal class BotleryRejilla(val cols: Int, anchoUtil: Int, val sep: Int, val padIzq: Int, ratio: Float, items: List<MediaItem>) {
    val proporcion = cols == NIVEL_PROPORCION
    private val slots = if (proporcion) SUBCOLUMNAS else cols
    val anchos = IntArray(slots)
    val xs = IntArray(slots)
    val n = items.size
    val filaTop: IntArray
    val filaAlto: IntArray
    val filaPrimero: IntArray
    val filas: Int
    val filaDe = IntArray(n)
    val colDe = IntArray(n)
    val xDe = IntArray(n)
    val anchoDe = IntArray(n)
    val spanDe = IntArray(n) { 1 }
    val finDeFila = BooleanArray(n)
    val altoContenido: Int
    /** Alto de fila + separación, solo como medida aproximada (precarga). */
    val paso: Int

    init {
        val sepH = if (proporcion) 0 else sep
        val util = (anchoUtil - sepH * (slots - 1)).coerceAtLeast(slots)
        val base = util / slots
        val resto = util % slots
        var x = padIzq
        for (j in 0 until slots) {
            anchos[j] = base + if (j < resto) 1 else 0
            xs[j] = x
            x += anchos[j] + sepH
        }
        val tops = IntArray(n + 1)
        val altos = IntArray(n + 1)
        val primeros = IntArray(n + 1)
        var f = -1
        var y = 0
        fun filaNueva(i: Int, alto: Int) {
            if (f >= 0) y += altos[f] + sep
            f++
            tops[f] = y; primeros[f] = i; altos[f] = alto
        }
        if (!proporcion) {
            val rowH = (anchos[0] / ratio).roundToInt().coerceAtLeast(1)
            for (i in 0 until n) {
                val c = i % cols
                if (c == 0) filaNueva(i, rowH)
                filaDe[i] = f; colDe[i] = c; xDe[i] = xs[c]; anchoDe[i] = anchos[c]; finDeFila[i] = c == cols - 1
            }
        } else if (n > 0) {
            val total = anchoUtil.toFloat().coerceAtLeast(1f)
            val objetivo = total * ALTO_OBJETIVO_FILA
            val razones = FloatArray(n) { razonDe(items[it]) }
            var desde = 0
            for ((hasta, altoF) in filasJustificadas(razones, total, sep.toFloat(), objetivo)) {
                filaNueva(desde, altoF.roundToInt().coerceAtLeast(1))
                // Límites en subcolumnas por redondeo acumulado; una fila llena acaba exacto en SUBCOLUMNAS.
                var suma = 0f
                for (k in desde until hasta) suma += razones[k] * altoF
                val llena = suma + sep * (hasta - desde - 1) >= total - 1f
                var acum = 0f
                var b0 = 0
                for (k in desde until hasta) {
                    val ultimo = k == hasta - 1
                    acum += razones[k] * altoF + if (ultimo) 0f else sep.toFloat()
                    var b1 = if (ultimo && llena) SUBCOLUMNAS else (acum / total * SUBCOLUMNAS).roundToInt()
                    b1 = b1.coerceIn(b0 + 1, SUBCOLUMNAS - (hasta - 1 - k))
                    filaDe[k] = f; colDe[k] = b0; spanDe[k] = b1 - b0; finDeFila[k] = ultimo
                    xDe[k] = xs[b0]
                    var w = 0
                    for (j in b0 until b1) w += anchos[j]
                    anchoDe[k] = if (ultimo) w else (w - sep).coerceAtLeast(1)
                    b0 = b1
                }
                desde = hasta
            }
        }
        filas = f + 1
        filaTop = tops.copyOf(filas)
        filaAlto = altos.copyOf(filas)
        filaPrimero = primeros.copyOf(filas)
        altoContenido = if (filas == 0) 0 else filaTop[filas - 1] + filaAlto[filas - 1]
        paso = if (filas == 0) 1 else ((altoContenido + sep).toFloat() / filas).roundToInt().coerceAtLeast(1)
    }

    fun top(i: Int): Int = filaTop[filaDe[i]]
    fun alto(i: Int): Int = filaAlto[filaDe[i]]

    /** Primera fila cuyo final pasa de [y] (búsqueda binaria). */
    fun filaEn(y: Float): Int {
        if (filas == 0) return 0
        var lo = 0
        var hi = filas - 1
        while (lo < hi) {
            val m = (lo + hi) ushr 1
            if (filaTop[m] + filaAlto[m] <= y) lo = m + 1 else hi = m
        }
        return lo
    }

    /** Elemento de la fila [f] bajo la coordenada [x] (el último cuyo borde izquierdo no pasa de ella). */
    fun colEn(f: Int, x: Float): Int {
        val ini = filaPrimero[f]
        val fin = if (f + 1 < filas) filaPrimero[f + 1] else n
        var k = ini
        for (i in ini until fin) if (xDe[i] <= x) k = i
        return k
    }

    /** Índice del elemento bajo ([x], [y]) en coordenadas de contenido; -1 si no hay. */
    fun indiceEn(x: Float, y: Float): Int {
        if (filas == 0 || y < 0f || y > altoContenido) return -1
        return colEn(filaEn(y), x)
    }

    fun desplazamientoMax(altoVisor: Int, padSup: Int, padInf: Int): Float =
        (altoContenido + padSup + padInf - altoVisor).coerceAtLeast(0).toFloat()

    /** (índice, desplazamiento) para `requestScrollToItem` que deja el contenido en [s]. */
    fun posicionPara(s: Float): Pair<Int, Int> {
        if (filas == 0) return 0 to 0
        val f = filaEn(s)
        return filaPrimero[f] to (s - filaTop[f]).toInt().coerceAtLeast(0)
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

    /** Devuelve la miniatura (de caché si ya tiene al menos ~75 % de [px] en su lado mayor) o la carga; [ajustar] = Scale.FIT (conserva la proporción completa). */
    suspend fun cargar(item: MediaItem, px: Int, ajustar: Boolean = false): ImageBitmap? {
        cache.get(item.uri)?.let { if (item.isVideo || maxOf(it.width, it.height) >= px * 3 / 4) return it }
        if (item.uri in fallidos) return cache.get(item.uri)
        enCurso.add(item.uri)
        try {
            val img = if (item.isVideo) {
                VideoThumbnailLoader.loadThumbnail(context, item.uri)?.let { reducir(it, px) }?.asImageBitmap()
            } else {
                val req = ImageRequest.Builder(context)
                    .data(item.uri)
                    .size(px, px)
                    .scale(if (ajustar) Scale.FIT else Scale.FILL)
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
        val top = y0 + r.filaTop[f]
        if (top > hasta) break
        val ini = r.filaPrimero[f]
        val fin = if (f + 1 < r.filas) r.filaPrimero[f + 1] else items.size
        for (i in ini until fin) {
            val x = r.xDe[i].toFloat()
            dst.set(x, top, x + r.anchoDe[i], top + r.filaAlto[f])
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
        return rejillas.getOrPut(c) { BotleryRejilla(c, tamano.width - padIzq - padDer, sep, padIzq, ratio, items) }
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
        return r.indiceEn(p.x, y)
    }

    /** Desplazamiento del nivel [c] con la celda ancla bajo el pivote en la misma fracción vertical. */
    fun desplazamiento(c: Int): Float = desplazamientos.getOrPut(c) {
        val r = rejilla(c)
        if (r.filas == 0 || ancla !in items.indices) return@getOrPut 0f
        val s = padSup + r.top(ancla) + fraccion * r.alto(ancla) - pivote.y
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
        ancla = r.colEn(r.filaEn(cy), pivote.x).coerceIn(0, items.size - 1)
        fraccion = ((cy - r.top(ancla)) / r.alto(ancla)).coerceIn(0f, 1f)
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
