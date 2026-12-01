package com.ojitos369.lumaloop.editor

import com.ojitos369.lumaloop.editor.logica.AjusteTono
import com.ojitos369.lumaloop.editor.logica.FiltroGalaxy
import com.ojitos369.lumaloop.editor.logica.PERSPECTIVA_MAXIMA
import com.ojitos369.lumaloop.editor.logica.ProporcionRecorte
import com.ojitos369.lumaloop.editor.logica.RecorteNormalizado
import com.ojitos369.lumaloop.editor.logica.TonoGalaxy
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * La edición de video como parámetros: nada se recodifica hasta guardar. La vista previa (ExoPlayer) y la exportación
 * (Transformer) interpretan la misma instancia. [rotacion] va en grados en sentido horario (0, 90, 180, 270).
 */
data class EdicionVideo(
    val duracionMs: Long,
    val inicioMs: Long = 0,
    val finMs: Long = duracionMs,
    val velocidad: Float = 1f,
    val silenciar: Boolean = false,
    val rotacion: Int = 0,
    val modoAudio: ModoAudioVideo = if (silenciar) ModoAudioVideo.SILENCIO else ModoAudioVideo.ORIGINAL,
    val audioReemplazoUri: String? = null,
    /** Recorte espacial normalizado (0..1) sobre el cuadro ya rotado; ver [RecorteVideo]. */
    val recorte: RecorteNormalizado = RecorteNormalizado(),
    val proporcion: ProporcionRecorte = ProporcionRecorte.LIBRE,
    /** Orientación de la proporción fija (16:9 → 9:16). */
    val vertical: Boolean = false,
    /** «Original» en Proporción: el recorte conserva el ratio del cuadro (el enum compartido aún no lo tiene). */
    val proporcionOriginal: Boolean = false,
    /** Volteo horizontal de la vista (se aplica después de rotar y enderezar). */
    val volteado: Boolean = false,
    /** Enderezado libre en grados (-45..45, horario), con escala para no dejar bordes; ver [EnderezadoVideo]. */
    val enderezado: Float = 0f,
    /** Perspectiva horizontal (-100..100). */
    val perspectivaH: Float = 0f,
    /** Perspectiva vertical (-100..100). */
    val perspectivaV: Float = 0f,
    /** Volumen del sonido original, 0..100. */
    val volumen: Int = 100,
    /** Lado corto de la salida en px; null = resolución original. */
    val ladoCortoSalida: Int? = null,
    val codec: CodecVideo = CodecVideo.H264,
    val filtro: FiltroGalaxy = FiltroGalaxy.ORIGINAL,
    /** Intensidad del filtro activo (0..1). */
    val intensidadFiltro: Float = 1f,
    val tono: TonoGalaxy = TonoGalaxy(),
    val decoraciones: List<Decoracion> = emptyList(),
) {
    val conCambios: Boolean
        get() = inicioMs > 0 || finMs < duracionMs || velocidad != 1f || modoAudio != ModoAudioVideo.ORIGINAL || silenciar ||
            rotacion % 360 != 0 || !recorte.esCompleto || volteado || enderezado != 0f ||
            abs(perspectivaH) >= 0.5f || abs(perspectivaV) >= 0.5f ||
            volumen != 100 || ladoCortoSalida != null || codec != CodecVideo.H264 ||
            (filtro != FiltroGalaxy.ORIGINAL && intensidadFiltro > 1e-3f) ||
            !tono.esIdentidad || decoraciones.isNotEmpty()

    val modoAudioEfectivo: ModoAudioVideo
        get() = if (silenciar) ModoAudioVideo.SILENCIO else modoAudio

    /** Duración del archivo resultante: el tramo recortado dividido entre la velocidad. */
    val duracionSalidaMs: Long get() = ((finMs - inicioMs) / velocidad.toDouble()).roundToLong()
}

enum class ModoAudioVideo { ORIGINAL, SILENCIO, REEMPLAZO }

/** Códec de la copia (menú ⋮ › Tamaño y formato). */
enum class CodecVideo(val etiqueta: String, val mime: String) {
    H264("H.264 (más compatible)", "video/avc"),
    HEVC("HEVC", "video/hevc"),
}

/**
 * Línea de tiempo de Recortar: con zoom 1 todo el video cabe en el ancho; con zoom z se ve duración/z a partir de
 * [inicioMs]. Las x son relativas al borde izquierdo del área de miniaturas.
 */
data class VistaTira(val zoom: Float = 1f, val inicioMs: Double = 0.0)

object TiraVideo {
    const val ZOOM_MIN = 1f
    const val ZOOM_MAX = 20f

    fun msPorPx(duracionMs: Long, anchoPx: Float, zoom: Float): Double =
        max(duracionMs, 1L).toDouble() / (max(anchoPx, 1f) * zoom.coerceIn(ZOOM_MIN, ZOOM_MAX))

    fun visibleMs(duracionMs: Long, zoom: Float): Double = max(duracionMs, 1L) / zoom.coerceIn(ZOOM_MIN, ZOOM_MAX).toDouble()

    fun limitar(v: VistaTira, duracionMs: Long): VistaTira {
        val z = if (v.zoom.isFinite()) v.zoom.coerceIn(ZOOM_MIN, ZOOM_MAX) else ZOOM_MIN
        val tope = max(0.0, max(duracionMs, 1L) - visibleMs(duracionMs, z))
        val i = if (v.inicioMs.isFinite()) v.inicioMs.coerceIn(0.0, tope) else 0.0
        return VistaTira(z, i)
    }

    fun msAX(ms: Double, v: VistaTira, duracionMs: Long, anchoPx: Float): Float =
        ((ms - v.inicioMs) / msPorPx(duracionMs, anchoPx, v.zoom)).toFloat()

    fun xAMs(x: Float, v: VistaTira, duracionMs: Long, anchoPx: Float): Double =
        v.inicioMs + x * msPorPx(duracionMs, anchoPx, v.zoom)

    /** Pellizco: multiplica el zoom por [factor] dejando fijo el instante bajo [focoX]. */
    fun zoomEnFoco(v: VistaTira, factor: Float, focoX: Float, duracionMs: Long, anchoPx: Float): VistaTira {
        if (!factor.isFinite() || factor <= 0f) return limitar(v, duracionMs)
        val msFoco = xAMs(focoX, v, duracionMs, anchoPx)
        val z = (v.zoom * factor).coerceIn(ZOOM_MIN, ZOOM_MAX)
        return limitar(VistaTira(z, msFoco - focoX * msPorPx(duracionMs, anchoPx, z)), duracionMs)
    }

    /** Un dedo con zoom: arrastrar [dxPx] a la derecha muestra lo anterior. */
    fun desplazar(v: VistaTira, dxPx: Float, duracionMs: Long, anchoPx: Float): VistaTira =
        limitar(v.copy(inicioMs = v.inicioMs - dxPx * msPorPx(duracionMs, anchoPx, v.zoom)), duracionMs)

    /** Durante la reproducción: si el cabezal sale de la vista, pasa de página para que quede cerca de la izquierda. */
    fun seguir(v: VistaTira, cabezalMs: Long, duracionMs: Long): VistaTira {
        val vis = visibleMs(duracionMs, v.zoom)
        return if (cabezalMs < v.inicioMs || cabezalMs > v.inicioMs + vis) limitar(v.copy(inicioMs = cabezalMs - vis * 0.1), duracionMs)
        else v
    }
}

/**
 * Enderezado libre: rota el cuadro (ya girado 90° si aplica) [grados] y lo escala lo justo para que no queden bordes;
 * el tamaño de salida no cambia. Sin Android: se prueba en la JVM.
 */
object EnderezadoVideo {
    const val MAXIMO = 45f

    /** Escala mínima para que un cuadro [ancho]x[alto] rotado cubra el original: cos + max(w/h, h/w)·sen. */
    fun escala(grados: Float, ancho: Float, alto: Float): Float {
        if (grados == 0f || ancho <= 0f || alto <= 0f) return 1f
        val r = Math.toRadians(kotlin.math.abs(grados).toDouble())
        val ratio = max(ancho / alto, alto / ancho)
        return (kotlin.math.cos(r) + ratio * kotlin.math.sin(r)).toFloat()
    }

    /**
     * Matriz 3x3 (fila mayor, formato `android.graphics.Matrix.setValues`) en NDC (arriba = +1) para Media3: escala,
     * rota [grados] en sentido horario en pantalla y voltea en horizontal si [volteado]. En NDC un cuadro no cuadrado
     * se deforma al rotar, así que se pasa a píxeles (S), se rota y se regresa (S⁻¹): M = H·S⁻¹·k·R·S.
     */
    fun matrizNdc(grados: Float, volteado: Boolean, ancho: Float, alto: Float): FloatArray {
        val k = escala(grados, ancho, alto)
        val phi = Math.toRadians(-grados.toDouble()) // horario en pantalla = ángulo negativo con y hacia arriba
        val c = kotlin.math.cos(phi).toFloat() * k
        val s = kotlin.math.sin(phi).toFloat() * k
        val hw = if (ancho > 0f && alto > 0f) alto / ancho else 1f
        val wh = if (ancho > 0f && alto > 0f) ancho / alto else 1f
        val f = if (volteado) -1f else 1f
        return floatArrayOf(f * c, f * -s * hw, 0f, s * wh, c, 0f, 0f, 0f, 1f)
    }

    /** Aplica la matriz a un punto NDC. */
    fun aplicar(m: FloatArray, x: Float, y: Float): Pair<Float, Float> =
        (m[0] * x + m[1] * y + m[2]) to (m[3] * x + m[4] * y + m[5])
}

/**
 * Corrección de perspectiva horizontal y vertical (-100..100).
 * - Exportación: homografía exacta 3×3 en NDC (`matrizNdc` / `matrizGl` 4×4 column-major para `GlMatrixTransformation`)
 *   equivalente a `esquinasPerspectiva` de foto: estrecha el borde indicado hasta un 30 % y lo estira a [-1, 1]².
 * - Vista previa: `graphicsLayer` usa `rotationX`/`rotationY` + escala compensatoria para aproximar el mismo
 *   escorzo sin esquinas negras y a 120 fps sin reconstruir el grafo de ExoPlayer al arrastrar.
 */
object PerspectivaVideo {
    data class VistaPrevia3D(
        val rotationX: Float = 0f,
        val rotationY: Float = 0f,
        val scaleX: Float = 1f,
        val scaleY: Float = 1f,
        val cameraDistance: Float = 8f,
    )

    fun activa(perspectivaH: Float, perspectivaV: Float): Boolean =
        abs(perspectivaH) >= 0.5f || abs(perspectivaV) >= 0.5f

    /**
     * Esquinas del cuadrilátero fuente en NDC [-1, 1] (y hacia arriba), orden:
     * inf-izq, inf-der, sup-der, sup-izq (8 floats: x0,y0..x3,y3).
     */
    fun esquinasNdc(perspectivaH: Float, perspectivaV: Float): FloatArray {
        val h = (perspectivaH / 100f).coerceIn(-1f, 1f) * PERSPECTIVA_MAXIMA
        val v = (perspectivaV / 100f).coerceIn(-1f, 1f) * PERSPECTIVA_MAXIMA
        val izqN = if (h < 0f) -h else 0f
        val derN = if (h > 0f) h else 0f
        val arrN = if (v < 0f) -v else 0f
        val abaN = if (v > 0f) v else 0f
        return floatArrayOf(
            -1f + abaN, -1f + izqN,
            1f - abaN, -1f + derN,
            1f - arrN, 1f - derN,
            -1f + arrN, 1f - izqN,
        )
    }

    /**
     * Matriz proyectiva 3×3 (fila mayor) en NDC que mapea [esquinasNdc] sobre el cuadrado completo [-1, 1]².
     * Devuelve la identidad si no hay perspectiva activa. Sin Android: se prueba en la JVM.
     */
    fun matrizNdc(perspectivaH: Float, perspectivaV: Float): FloatArray {
        if (!activa(perspectivaH, perspectivaV)) {
            return floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        }
        val p = esquinasNdc(perspectivaH, perspectivaV)
        val x0 = p[0]; val y0 = p[1]
        val x1 = p[2]; val y1 = p[3]
        val x2 = p[4]; val y2 = p[5]
        val x3 = p[6]; val y3 = p[7]

        val dx1 = x1 - x2
        val dx2 = x3 - x2
        val sx = x0 - x1 + x2 - x3
        val dy1 = y1 - y2
        val dy2 = y3 - y2
        val sy = y0 - y1 + y2 - y3
        val det = dx1 * dy2 - dx2 * dy1
        if (abs(det) < 1e-6f) return floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

        val g = (sx * dy2 - sy * dx2) / det
        val h = (dx1 * sy - dy1 * sx) / det
        val a = x1 - x0 + g * x1
        val b = x3 - x0 + h * x3
        val c = x0
        val d = y1 - y0 + g * y1
        val e = y3 - y0 + h * y3
        val f = y0

        // Adjunta de S = [[a,b,c],[d,e,f],[g,h,1]]
        val r00 = e - f * h; val r01 = c * h - b; val r02 = b * f - c * e
        val r10 = f * g - d; val r11 = a - c * g; val r12 = c * d - a * f
        val r20 = d * h - e * g; val r21 = b * g - a * h; val r22 = a * e - b * d

        // T = U⁻¹ · adj(S), con U⁻¹ = [[2,0,-1],[0,2,-1],[0,0,1]]
        val t00 = 2f * r00 - r20; val t01 = 2f * r01 - r21; val t02 = 2f * r02 - r22
        val t10 = 2f * r10 - r20; val t11 = 2f * r11 - r21; val t12 = 2f * r12 - r22
        val w = if (abs(r22) > 1e-6f) r22 else 1f
        return floatArrayOf(
            t00 / w, t01 / w, t02 / w,
            t10 / w, t11 / w, t12 / w,
            r20 / w, r21 / w, 1f,
        )
    }

    /** Matriz OpenGL 4×4 (column-major) para `GlMatrixTransformation.getGlMatrixArray`. */
    fun matrizGl(perspectivaH: Float, perspectivaV: Float): FloatArray {
        val m = matrizNdc(perspectivaH, perspectivaV)
        return floatArrayOf(
            m[0], m[3], 0f, m[6],
            m[1], m[4], 0f, m[7],
            0f, 0f, 1f, 0f,
            m[2], m[5], 0f, m[8],
        )
    }

    /** Aplica la homografía 3×3 [m] a un punto NDC `(x, y)` dividiendo por `w`. */
    fun aplicar(m: FloatArray, x: Float, y: Float): Pair<Float, Float> {
        val w = (m[6] * x + m[7] * y + m[8]).let { if (abs(it) < 1e-6f) 1f else it }
        return ((m[0] * x + m[1] * y + m[2]) / w) to ((m[3] * x + m[4] * y + m[5]) / w)
    }

    /** Parámetros aproximados de `graphicsLayer` para la vista previa sin bordes negros. */
    fun vistaPrevia(perspectivaH: Float, perspectivaV: Float, anchoPx: Float, altoPx: Float, density: Float): VistaPrevia3D {
        if (!activa(perspectivaH, perspectivaV) || anchoPx <= 0f || altoPx <= 0f || density <= 0f) {
            return VistaPrevia3D()
        }
        val h = (perspectivaH / 100f).coerceIn(-1f, 1f)
        val v = (perspectivaV / 100f).coerceIn(-1f, 1f)
        val pxPorDp = 72f * density
        val distPx = max(8f * pxPorDp, 1.8f * min(anchoPx, altoPx))
        val camDist = distPx / pxPorDp
        // Relación de escorzo equivalente al estrechamiento máximo de 30 % en ±100: 0.3 / 1.7 ≈ 0.1765.
        val factor = PERSPECTIVA_MAXIMA / (2f - PERSPECTIVA_MAXIMA)
        val sinY = (factor * abs(h) * distPx / (anchoPx / 2f)).coerceIn(0f, 0.65f)
        val sinX = (factor * abs(v) * distPx / (altoPx / 2f)).coerceIn(0f, 0.65f)
        val radY = asin(sinY)
        val radX = asin(sinX)
        val degY = Math.toDegrees(radY.toDouble()).toFloat()
        val degX = Math.toDegrees(radX.toDouble()).toFloat()
        val dz = (anchoPx / 2f) * sinY + (altoPx / 2f) * sinX
        val margen = 1f + dz / distPx
        return VistaPrevia3D(
            rotationX = if (v >= 0f) degX else -degX,
            rotationY = if (h >= 0f) -degY else degY,
            scaleX = margen / cos(radY).coerceAtLeast(0.5f),
            scaleY = margen / cos(radX).coerceAtLeast(0.5f),
            cameraDistance = camDist,
        )
    }
}

/** Cálculos puros del editor de video (línea de tiempo, fotogramas, recorte). Sin Android: se prueban en la JVM. */
object CalculoEditorVideo {
    /** Duración exportada y tramo de reemplazo: conserva la velocidad visual y nunca supera el audio disponible. */
    fun recorteAudio(duracionVideoMs: Long, duracionAudioMs: Long): Pair<Long, Long> {
        val duracion = duracionVideoMs.coerceAtLeast(0L)
        return 0L to min(duracion, duracionAudioMs.coerceAtLeast(0L))
    }
    const val FPS_RESPALDO = 30f
    val VELOCIDADES = listOf(0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f)
    const val VELOCIDAD_MIN = 0.25f
    const val VELOCIDAD_MAX = 2f

    /** Tasa usable: la leída del archivo si es razonable; si no, 30 fps. */
    fun fpsValido(fps: Float?): Float =
        if (fps == null || !fps.isFinite() || fps < 1f || fps > 480f) FPS_RESPALDO else fps

    fun msPorFotograma(fps: Float): Double = 1000.0 / fpsValido(fps)

    /** Recorte mínimo: un fotograma completo (redondeado hacia arriba). */
    fun recorteMinimoMs(fps: Float): Long = ceil(msPorFotograma(fps)).toLong()

    // ---- Zoom: ms por píxel ----

    /** Zoom mínimo (más alejado): todo el video cabe en [anchoPx]. */
    fun msPorPxMaximo(duracionMs: Long, anchoPx: Float): Double =
        max(duracionMs, 1L).toDouble() / max(anchoPx, 1f)

    /** Zoom máximo (más cerca): un fotograma ocupa [pxPorFotograma] (≈ 60 dp). */
    fun msPorPxMinimo(fps: Float, pxPorFotograma: Float): Double = msPorFotograma(fps) / max(pxPorFotograma, 1f)

    /** Limita al rango; si el video es tan corto que el mínimo supera al máximo, manda el mínimo. */
    fun limitarZoom(msPorPx: Double, minimo: Double, maximo: Double): Double =
        msPorPx.coerceIn(minimo, max(minimo, maximo))

    /** Pellizco o botones: [factor] > 1 acerca (menos ms por píxel). */
    fun aplicarZoom(msPorPx: Double, factor: Float, minimo: Double, maximo: Double): Double =
        if (factor <= 0f || !factor.isFinite()) limitarZoom(msPorPx, minimo, maximo)
        else limitarZoom(msPorPx / factor, minimo, maximo)

    // ---- Conversión ms <-> px (el cabezal queda fijo en [centroPx] y la tira se mueve debajo) ----

    fun msAPx(ms: Double, cabezalMs: Long, msPorPx: Double, centroPx: Float): Float =
        (centroPx + (ms - cabezalMs) / msPorPx).toFloat()

    fun pxAMs(px: Float, cabezalMs: Long, msPorPx: Double, centroPx: Float): Double =
        cabezalMs + (px - centroPx) * msPorPx

    /** Arrastrar la tira [dxPx] a la derecha lleva el cabezal hacia atrás en el tiempo. */
    fun arrastrar(cabezalMs: Long, dxPx: Float, msPorPx: Double, duracionMs: Long): Long =
        (cabezalMs - dxPx * msPorPx).roundToLong().coerceIn(0L, max(duracionMs, 0L))

    // ---- Fotogramas ----

    /** Índice del fotograma más cercano a [ms]. */
    fun indiceFotograma(ms: Long, fps: Float): Long = (ms * fpsValido(fps) / 1000.0).roundToLong()

    /**
     * Instante del fotograma [indice], redondeado hacia abajo: un seek exacto muestra el primer cuadro con tiempo
     * mayor o igual, así que redondear hacia arriba saltaría al siguiente.
     */
    fun tiempoFotograma(indice: Long, fps: Float): Long = floor(indice * 1000.0 / fpsValido(fps)).toLong()

    /** Lleva [ms] al fotograma más cercano, dentro del video. */
    fun ajustarAFotograma(ms: Long, fps: Float, duracionMs: Long): Long =
        tiempoFotograma(indiceFotograma(ms, fps), fps).coerceIn(0L, max(duracionMs, 0L))

    /** Avanza (delta > 0) o retrocede (delta < 0) fotogramas desde el más cercano a [ms]. */
    fun pasoFotograma(ms: Long, fps: Float, duracionMs: Long, delta: Int): Long {
        val i = max(0L, indiceFotograma(ms, fps) + delta)
        return tiempoFotograma(i, fps).coerceIn(0L, max(duracionMs, 0L))
    }

    // ---- Edición ----

    /** Nuevo inicio: entre 0 y el fin menos un fotograma. */
    fun conInicio(e: EdicionVideo, ms: Long, fps: Float): EdicionVideo {
        val tope = max(0L, e.finMs - recorteMinimoMs(fps))
        return e.copy(inicioMs = ms.coerceIn(0L, tope))
    }

    /** Nuevo fin: entre el inicio más un fotograma y la duración. */
    fun conFin(e: EdicionVideo, ms: Long, fps: Float): EdicionVideo {
        val piso = min(e.duracionMs, e.inicioMs + recorteMinimoMs(fps))
        return e.copy(finMs = ms.coerceIn(piso, e.duracionMs))
    }

    fun conVelocidad(e: EdicionVideo, v: Float): EdicionVideo =
        e.copy(velocidad = if (v.isFinite()) v.coerceIn(VELOCIDAD_MIN, VELOCIDAD_MAX) else 1f)

    /**
     * Gira la vista 90° horario; el recorte gira con el cuadro y la proporción fija cambia de orientación. Con volteo,
     * girar la vista a la derecha equivale a girar el cuadro a la izquierda (H·R(90) = R(-90)·H).
     */
    fun rotada(e: EdicionVideo): EdicionVideo = e.copy(
        rotacion = (e.rotacion + if (e.volteado) 270 else 90) % 360,
        recorte = RecorteVideo.rotarHorario(e.recorte),
        vertical = if (e.proporcion == ProporcionRecorte.LIBRE) e.vertical else !e.vertical,
        perspectivaH = -e.perspectivaV,
        perspectivaV = e.perspectivaH,
    )

    /**
     * La duración real llegó (del reproductor): si el fin estaba al final se mueve al nuevo final; el resto se acota.
     */
    fun conDuracion(e: EdicionVideo, duracionMs: Long, fps: Float): EdicionVideo {
        if (duracionMs <= 0 || duracionMs == e.duracionMs) return e
        val fin = if (e.finMs >= e.duracionMs) duracionMs else min(e.finMs, duracionMs)
        val inicio = min(e.inicioMs, max(0L, fin - recorteMinimoMs(fps)))
        return e.copy(duracionMs = duracionMs, inicioMs = inicio, finMs = fin)
    }

    /** Media3 rota en sentido antihorario; la edición guarda grados en sentido horario. */
    fun gradosAntihorario(rotacionHoraria: Int): Float = ((360 - rotacionHoraria % 360) % 360).toFloat()

    // ---- Miniaturas ----

    /**
     * Duración que cubre cada miniatura: un fotograma por potencias de dos hasta que la miniatura mida al menos
     * [anchoMiniPx]. Los niveles discretos hacen que los instantes se repitan entre zooms y la caché sirva.
     */
    fun duracionMiniatura(msPorPx: Double, anchoMiniPx: Float, fps: Float): Double {
        var t = msPorFotograma(fps)
        if (msPorPx <= 0 || !msPorPx.isFinite()) return t
        while (t / msPorPx < anchoMiniPx) t *= 2
        return t
    }

    /**
     * Inicios (ms) de las miniaturas que se ven en [0, anchoPx], más [margen] a cada lado para adelantar la carga.
     */
    fun miniaturasVisibles(
        cabezalMs: Long,
        msPorPx: Double,
        anchoPx: Float,
        centroPx: Float,
        duracionMiniMs: Double,
        duracionMs: Long,
        margen: Int = 1,
    ): List<Long> {
        if (duracionMs <= 0 || duracionMiniMs <= 0 || anchoPx <= 0f) return emptyList()
        val ultimo = floor((duracionMs - 1) / duracionMiniMs).toLong()
        val desde = (floor(pxAMs(0f, cabezalMs, msPorPx, centroPx) / duracionMiniMs).toLong() - margen).coerceIn(0L, ultimo)
        val hasta = (floor(pxAMs(anchoPx, cabezalMs, msPorPx, centroPx) / duracionMiniMs).toLong() + margen).coerceIn(0L, ultimo)
        return (desde..hasta).map { floor(it * duracionMiniMs).toLong() }
    }

    /** Voltea la vista en horizontal; el recorte y la perspectiva horizontal se reflejan con ella. */
    fun volteada(e: EdicionVideo): EdicionVideo = e.copy(
        volteado = !e.volteado,
        recorte = RecorteNormalizado(1f - e.recorte.der, e.recorte.arr, 1f - e.recorte.izq, e.recorte.aba),
        perspectivaH = -e.perspectivaH,
    )

    fun conEnderezado(e: EdicionVideo, grados: Float): EdicionVideo =
        e.copy(enderezado = if (grados.isFinite()) grados.coerceIn(-EnderezadoVideo.MAXIMO, EnderezadoVideo.MAXIMO) else 0f)

    fun conPerspectivaH(e: EdicionVideo, valor: Float): EdicionVideo =
        e.copy(perspectivaH = if (valor.isFinite()) valor.coerceIn(-100f, 100f) else 0f)

    fun conPerspectivaV(e: EdicionVideo, valor: Float): EdicionVideo =
        e.copy(perspectivaV = if (valor.isFinite()) valor.coerceIn(-100f, 100f) else 0f)

    fun conFiltro(e: EdicionVideo, filtro: FiltroGalaxy): EdicionVideo {
        val intensidad = if (filtro == FiltroGalaxy.ORIGINAL || e.filtro == FiltroGalaxy.ORIGINAL) 1f else e.intensidadFiltro
        return e.copy(filtro = filtro, intensidadFiltro = intensidad)
    }

    fun conIntensidadFiltro(e: EdicionVideo, intensidad: Float): EdicionVideo =
        e.copy(intensidadFiltro = if (intensidad.isFinite()) intensidad.coerceIn(0f, 1f) else 1f)

    fun conTono(e: EdicionVideo, ajuste: AjusteTono, valor: Int): EdicionVideo {
        val acotado = valor.coerceIn(-100, 100)
        val nuevoTono = if (acotado == 0) TonoGalaxy(e.tono.valores - ajuste) else e.tono.con(ajuste, acotado)
        return e.copy(tono = nuevoTono)
    }

    /** Nitidez y definición se omiten en video porque ColorGalaxy.efectosVideo solo usa matriz y LUT de color. */
    fun tonoSoportadoEnVideo(ajuste: AjusteTono): Boolean =
        ajuste != AjusteTono.NITIDEZ && ajuste != AjusteTono.DEFINICION

    fun conDecoraciones(e: EdicionVideo, decoraciones: List<Decoracion>): EdicionVideo =
        e.copy(decoraciones = decoraciones)

    fun conVolumen(e: EdicionVideo, v: Int): EdicionVideo = e.copy(volumen = v.coerceIn(0, 100))

    /** Todo como al abrir (Revertir), conservando la duración real ya leída. */
    fun revertida(e: EdicionVideo): EdicionVideo = EdicionVideo(e.duracionMs)

    // ---- Tamaño y formato ----

    private val LADOS_CORTOS = listOf(2160, 1440, 1080, 720, 480, 360, 240)

    /** Lados cortos ofrecidos además de Original: los comunes menores que el de la salida (hasta tres). */
    fun resolucionesMenores(ancho: Int, alto: Int): List<Int> {
        val corto = min(ancho, alto)
        return LADOS_CORTOS.filter { it < corto }.take(3)
    }

    /** Dimensiones (pares) de la salida con lado corto [ladoCorto]; null o mayor deja las de entrada. */
    fun dimensionesConLado(ancho: Int, alto: Int, ladoCorto: Int?): Pair<Int, Int> {
        if (ladoCorto == null || ancho <= 0 || alto <= 0 || ladoCorto >= min(ancho, alto)) return ancho to alto
        val f = ladoCorto.toDouble() / min(ancho, alto)
        fun par(v: Double) = max(2, (v / 2).roundToLong().toInt() * 2)
        return par(ancho * f) to par(alto * f)
    }

    /** «m:ss» como la galería (redondeo al segundo más cercano). */
    fun formatoCorto(ms: Long): String {
        val t = (max(0L, ms) + 500) / 1000
        val h = t / 3600
        return if (h > 0) "%d:%02d:%02d".format(java.util.Locale.ROOT, h, t / 60 % 60, t % 60)
        else "%d:%02d".format(java.util.Locale.ROOT, t / 60, t % 60)
    }

    // ---- Textos y destino ----

    /** «m:ss.mmm» o «h:mm:ss.mmm». */
    fun formatoTiempo(ms: Long): String {
        val t = max(0L, ms)
        val h = t / 3_600_000
        val m = t / 60_000 % 60
        val s = t / 1000 % 60
        val mil = t % 1000
        return if (h > 0) "%d:%02d:%02d.%03d".format(java.util.Locale.ROOT, h, m, s, mil) else "%d:%02d.%03d".format(java.util.Locale.ROOT, m, s, mil)
    }

    /** «video.mp4» → «video_editado.mp4» (siempre MP4: es lo que escribe Transformer). */
    fun nombreEditado(nombre: String): String {
        val base = nombre.substringBeforeLast('.').ifBlank { "video" }
        return "${base}_editado.mp4"
    }

    /** Mismo álbum si MediaStore admite videos ahí; si no, `Movies/`. */
    fun carpetaVideoJunto(rutaRelativa: String): String =
        rutaRelativa.takeIf { r -> listOf("DCIM/", "Movies/", "Pictures/").any { r.startsWith(it) } } ?: "Movies/"

    /**
     * Escala para que el video, girado 90° o 270°, siga cabiendo en la caja: el reproductor lo ajusta sin girar y
     * luego la capa gráfica lo rota.
     */
    fun escalaRotada(cajaW: Float, cajaH: Float, videoW: Float, videoH: Float, rotacion: Int): Float {
        if (rotacion % 180 == 0 || cajaW <= 0f || cajaH <= 0f || videoW <= 0f || videoH <= 0f) return 1f
        val f = min(cajaW / videoW, cajaH / videoH)
        val w = videoW * f
        val h = videoH * f
        return min(cajaW / h, cajaH / w)
    }
}
