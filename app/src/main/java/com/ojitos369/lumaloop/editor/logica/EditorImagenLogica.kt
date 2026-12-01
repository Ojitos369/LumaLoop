package com.ojitos369.lumaloop.editor.logica

import androidx.compose.ui.geometry.Offset
import com.ojitos369.lumaloop.editor.Decoracion
import com.ojitos369.lumaloop.editor.HerramientaDibujo
import com.ojitos369.lumaloop.editor.StickerDeco
import com.ojitos369.lumaloop.editor.TextoDeco
import com.ojitos369.lumaloop.editor.TrazoDeco
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

const val MAX_PIXELES_SALIDA = 24_000_000L
const val MIN_TAMANO_RECORTE = 0.06f

/** Proporción fija o libre para el recorte. */
enum class ProporcionRecorte(val etiqueta: String, val ratio: Float?) {
    LIBRE("Libre", null),
    R_1_1("1:1", 1f),
    R_4_3("4:3", 4f / 3f),
    R_16_9("16:9", 16f / 9f),
    /** Proporción de la pantalla del teléfono; su ratio sale de [ratioEfectivo] con el ratio real de pantalla. */
    WALLPAPER("Wallpaper", null),
    /** Proporción original de la imagen (ya rotada); su ratio sale de [ratioEfectivo] con `ratioOriginal`. */
    ORIGINAL("Original", null),
}

/**
 * Contrato compartido por los editores de imagen y video: ratio ancho/alto efectivo de [prop].
 * [ratioPantalla] es lado mayor / lado menor de la pantalla (≥ 1). Las proporciones fijas se expresan
 * en horizontal (≥ 1); [vertical] = true las invierte (p. ej. 16:9 → 9:16). LIBRE devuelve null.
 * ORIGINAL devuelve [ratioOriginal] (ancho/alto del cuadro rotado) o null si no se conoce.
 */
fun ratioEfectivo(
    prop: ProporcionRecorte,
    vertical: Boolean,
    ratioPantalla: Float,
    ratioOriginal: Float? = null,
): Float? {
    val base = when (prop) {
        ProporcionRecorte.LIBRE -> return null
        // ORIGINAL conserva el ratio del cuadro rotado tal cual (sin invertir); sin dato se comporta como libre.
        ProporcionRecorte.ORIGINAL -> return ratioOriginal?.takeIf { it > 0f }
        ProporcionRecorte.WALLPAPER -> ratioPantalla.coerceAtLeast(1f)
        else -> prop.ratio ?: return null
    }
    return if (vertical) 1f / base else base
}

/** Orientación por defecto de una proporción fija: vertical si el cuadro (ya rotado/girado) es más alto que ancho; cuadrado = horizontal. */
fun orientacionVerticalPorDefecto(anchoRotado: Int, altoRotado: Int): Boolean = altoRotado > anchoRotado

/** Borde o esquina manipulada en el recorte interactivo. */
enum class AsideroRecorte {
    CENTRO,
    SUP_IZQ, SUP_DER, INF_IZQ, INF_DER,
    ARRIBA, ABAJO, IZQUIERDA, DERECHA,
}

/** Rectángulo de recorte en coordenadas normalizadas (0..1) respecto al cuadro ya rotado/enderezado. */
data class RecorteNormalizado(
    val izq: Float = 0f,
    val arr: Float = 0f,
    val der: Float = 1f,
    val aba: Float = 1f,
) {
    val ancho: Float get() = (der - izq).coerceAtLeast(0f)
    val alto: Float get() = (aba - arr).coerceAtLeast(0f)
    val esCompleto: Boolean
        get() = abs(izq) < 1e-4f && abs(arr) < 1e-4f && abs(der - 1f) < 1e-4f && abs(aba - 1f) < 1e-4f
}

/** Rectángulo entero en píxeles de una imagen concreta. */
data class RectEntero(val izq: Int, val arr: Int, val der: Int, val aba: Int) {
    val ancho: Int get() = (der - izq).coerceAtLeast(1)
    val alto: Int get() = (aba - arr).coerceAtLeast(1)
}

/** Transformaciones geométricas no destructivas. */
data class TransformacionImagen(
    val rotacion90: Int = 0,
    val volteoHorizontal: Boolean = false,
    val enderezadoGrados: Float = 0f,
    val recorte: RecorteNormalizado = RecorteNormalizado(),
    val proporcion: ProporcionRecorte = ProporcionRecorte.LIBRE,
    val vertical: Boolean = false,
    /** Perspectiva horizontal -100..100: >0 estrecha el borde derecho (lo acerca), <0 el izquierdo. */
    val perspectivaH: Float = 0f,
    /** Perspectiva vertical -100..100: >0 estrecha el borde inferior, <0 el superior. */
    val perspectivaV: Float = 0f,
) {
    val rotacionNormalizada: Int get() = ((rotacion90 % 4) + 4) % 4
    val tienePerspectiva: Boolean get() = abs(perspectivaH) >= 0.5f || abs(perspectivaV) >= 0.5f
    val esIdentidad: Boolean
        get() = rotacionNormalizada == 0 && !volteoHorizontal && abs(enderezadoGrados) < 0.05f && recorte.esCompleto &&
            !tienePerspectiva
}

/** Fracción máxima del lado que se estrecha con la perspectiva a ±100. */
const val PERSPECTIVA_MAXIMA = 0.3f

/**
 * Cuadrilátero fuente (8 floats: sup-izq, sup-der, inf-der, inf-izq; x,y) dentro de [ancho]×[alto] que, estirado
 * con `Matrix.setPolyToPoly` sobre el rectángulo completo, produce la corrección de perspectiva. Como el cuadrilátero
 * queda siempre dentro de la imagen, el resultado nunca deja esquinas vacías.
 */
fun esquinasPerspectiva(ancho: Float, alto: Float, perspectivaH: Float, perspectivaV: Float): FloatArray {
    val h = (perspectivaH / 100f).coerceIn(-1f, 1f) * PERSPECTIVA_MAXIMA
    val v = (perspectivaV / 100f).coerceIn(-1f, 1f) * PERSPECTIVA_MAXIMA
    // Recorte vertical (mitad) de los bordes izquierdo y derecho; horizontal de los bordes superior e inferior.
    val izqY = if (h < 0f) -h * alto / 2f else 0f
    val derY = if (h > 0f) h * alto / 2f else 0f
    val arrX = if (v < 0f) -v * ancho / 2f else 0f
    val abaX = if (v > 0f) v * ancho / 2f else 0f
    return floatArrayOf(
        arrX, izqY,
        ancho - arrX, derY,
        ancho - abaX, alto - derY,
        abaX, alto - izqY,
    )
}

/** Filtros de color predefinidos (Original + 8 filtros). */
enum class FiltroImagen(val etiqueta: String) {
    ORIGINAL("Original"),
    VIVIDO("Vívido"),
    CALIDO("Cálido"),
    FRIO("Frío"),
    BLANCO_Y_NEGRO("B y N"),
    SEPIA("Sepia"),
    VINTAGE("Vintage"),
    MATE("Mate"),
    DRAMATICO("Dramático"),
}

/** Parámetros de color básicos en rango [-1f, 1f] (0f = sin cambio). */
data class AjustesImagen(
    val brillo: Float = 0f,
    val contraste: Float = 0f,
    val saturacion: Float = 0f,
    val calidez: Float = 0f,
    val sombras: Float = 0f,
    val realces: Float = 0f,
) {
    val esIdentidad: Boolean
        get() = abs(brillo) < 1e-3f && abs(contraste) < 1e-3f && abs(saturacion) < 1e-3f &&
            abs(calidez) < 1e-3f && abs(sombras) < 1e-3f && abs(realces) < 1e-3f
}

/** Color puntual: conserva los tonos cercanos a [tono] (0..360) con [tolerancia] en grados y pasa el resto a gris. */
data class ColorPuntualImagen(val tono: Float, val tolerancia: Float = TOLERANCIA_COLOR_PUNTUAL) {
    companion object {
        const val TOLERANCIA_COLOR_PUNTUAL = 30f
    }
}

/** Operación discreta en la lista de parámetros de la edición. */
sealed interface OperacionEdicion {
    data class Rotar90(val pasos: Int) : OperacionEdicion
    data object VoltearHorizontal : OperacionEdicion
    data class Enderezar(val grados: Float) : OperacionEdicion
    data class Perspectiva(val horizontal: Float, val vertical: Float) : OperacionEdicion
    data class Recortar(val recorte: RecorteNormalizado, val proporcion: ProporcionRecorte, val vertical: Boolean = false) : OperacionEdicion
    data class AplicarFiltro(val filtro: FiltroGalaxy, val intensidad: Float) : OperacionEdicion
    data class AjustarTono(val tono: TonoGalaxy) : OperacionEdicion
    data class ColorPuntual(val color: ColorPuntualImagen) : OperacionEdicion
    data class Decorar(val decoraciones: List<Decoracion>) : OperacionEdicion
}

/**
 * Estado completo e inmutable de una edición de imagen.
 * Las [decoraciones] usan coordenadas normalizadas 0..1 sobre la imagen ya transformada (recortada y rotada),
 * como fija el contrato C2; al cambiar el recorte se reubican con [conRecorteEdicion].
 */
data class EdicionImagen(
    val transformacion: TransformacionImagen = TransformacionImagen(),
    val filtro: FiltroGalaxy = FiltroGalaxy.ORIGINAL,
    val intensidadFiltro: Float = 1f,
    val tono: TonoGalaxy = TonoGalaxy(),
    val colorPuntual: ColorPuntualImagen? = null,
    val decoraciones: List<Decoracion> = emptyList(),
) {
    val hayFiltro: Boolean get() = filtro != FiltroGalaxy.ORIGINAL && intensidadFiltro > 1e-3f

    /** Hay algún cambio de color (filtro, tono o color puntual). */
    val hayColor: Boolean get() = hayFiltro || !tono.esIdentidad || colorPuntual != null

    val hayCambios: Boolean
        get() = !transformacion.esIdentidad || hayColor || decoraciones.isNotEmpty()

    /** Lista ordenada de operaciones activas que describen esta edición. */
    fun operaciones(): List<OperacionEdicion> = buildList {
        val rot = transformacion.rotacionNormalizada
        if (rot != 0) add(OperacionEdicion.Rotar90(rot))
        if (transformacion.volteoHorizontal) add(OperacionEdicion.VoltearHorizontal)
        if (abs(transformacion.enderezadoGrados) >= 0.05f) {
            add(OperacionEdicion.Enderezar(transformacion.enderezadoGrados))
        }
        if (transformacion.tienePerspectiva) {
            add(OperacionEdicion.Perspectiva(transformacion.perspectivaH, transformacion.perspectivaV))
        }
        if (!transformacion.recorte.esCompleto) {
            add(OperacionEdicion.Recortar(transformacion.recorte, transformacion.proporcion, transformacion.vertical))
        }
        if (hayFiltro) add(OperacionEdicion.AplicarFiltro(filtro, intensidadFiltro.coerceIn(0f, 1f)))
        if (!tono.esIdentidad) add(OperacionEdicion.AjustarTono(tono))
        colorPuntual?.let { add(OperacionEdicion.ColorPuntual(it)) }
        if (decoraciones.isNotEmpty()) add(OperacionEdicion.Decorar(decoraciones))
    }
}

/** Pila inmutable/controlada para deshacer y rehacer estados completos de edición. */
class PilaHistorial<T>(inicial: T, private val capacidad: Int = 60) {
    private val pasado = ArrayDeque<T>()
    private val futuro = ArrayDeque<T>()
    var actual: T = inicial
        private set

    val puedeDeshacer: Boolean get() = pasado.isNotEmpty()
    val puedeRehacer: Boolean get() = futuro.isNotEmpty()

    /** Registra un nuevo estado si difiere del actual; limpia la rama de rehacer. */
    fun registrar(nuevo: T): Boolean {
        if (nuevo == actual) return false
        pasado.addLast(actual)
        while (pasado.size > capacidad) pasado.removeFirst()
        actual = nuevo
        futuro.clear()
        return true
    }

    fun deshacer(): T? {
        if (pasado.isEmpty()) return null
        futuro.addLast(actual)
        actual = pasado.removeLast()
        return actual
    }

    fun rehacer(): T? {
        if (futuro.isEmpty()) return null
        pasado.addLast(actual)
        actual = futuro.removeLast()
        return actual
    }
}

/** Dimensiones tras aplicar [rotacion90] cuartos de vuelta en sentido horario. */
fun dimensionesRotadas(ancho: Int, alto: Int, rotacion90: Int): Pair<Int, Int> {
    if (ancho <= 0 || alto <= 0) return 0 to 0
    val pasos = ((rotacion90 % 4) + 4) % 4
    return if (pasos % 2 == 1) alto to ancho else ancho to alto
}

/** Rota un rectángulo de recorte normalizado 90° en sentido horario: `(x, y) -> (1 - y, x)`. */
fun rotarRecorte90Horario(r: RecorteNormalizado): RecorteNormalizado =
    RecorteNormalizado(
        izq = (1f - r.aba).coerceIn(0f, 1f),
        arr = r.izq.coerceIn(0f, 1f),
        der = (1f - r.arr).coerceIn(0f, 1f),
        aba = r.der.coerceIn(0f, 1f),
    )

/** Voltea un rectángulo de recorte horizontalmente: `(x, y) -> (1 - x, y)`. */
fun voltearRecorteHorizontal(r: RecorteNormalizado): RecorteNormalizado =
    RecorteNormalizado(
        izq = (1f - r.der).coerceIn(0f, 1f),
        arr = r.arr.coerceIn(0f, 1f),
        der = (1f - r.izq).coerceIn(0f, 1f),
        aba = r.aba.coerceIn(0f, 1f),
    )

/** Rota los trazos 90° en sentido horario para mantenerlos alineados con la imagen. */
fun rotarTrazos90Horario(trazos: List<Trazo>): List<Trazo> =
    trazos.map { t -> t.copy(puntos = t.puntos.map { p -> Punto(1f - p.y, p.x) }) }

/** Voltea los trazos horizontalmente para mantenerlos alineados con la imagen. */
fun voltearTrazosHorizontal(trazos: List<Trazo>): List<Trazo> =
    trazos.map { t -> t.copy(puntos = t.puntos.map { p -> Punto(1f - p.x, p.y) }) }

/** Aplica [f] a cada posición de las decoraciones; ajusta rotación (grados) y tamaño de stickers, textos y trazos. */
private fun transformarDecoraciones(
    lista: List<Decoracion>,
    invertirRotacion: Boolean = false,
    deltaRot: Float = 0f,
    factorTamano: Float = 1f,
    f: (Offset) -> Offset,
): List<Decoracion> = lista.map { d ->
    fun rot(r: Float) = (if (invertirRotacion) -r else r) + deltaRot
    when (d) {
        is TrazoDeco -> d.copy(puntos = d.puntos.map(f), grosor = d.grosor * factorTamano)
        is StickerDeco -> d.copy(centro = f(d.centro), rotacion = rot(d.rotacion), escala = d.escala * factorTamano)
        is TextoDeco -> d.copy(centro = f(d.centro), rotacion = rot(d.rotacion), escala = d.escala * factorTamano)
    }
}

/** Rota las decoraciones 90° en sentido horario junto con la imagen: `(x, y) -> (1 - y, x)` y +90° a stickers y textos. */
fun rotarDecoraciones90Horario(lista: List<Decoracion>): List<Decoracion> =
    transformarDecoraciones(lista, deltaRot = 90f) { p -> Offset(1f - p.y, p.x) }

/** Voltea las decoraciones horizontalmente junto con la imagen: `(x, y) -> (1 - x, y)`; la rotación cambia de signo. */
fun voltearDecoracionesHorizontal(lista: List<Decoracion>): List<Decoracion> =
    transformarDecoraciones(lista, invertirRotacion = true) { p -> Offset(1f - p.x, p.y) }

/**
 * Reubica decoraciones normalizadas sobre el recorte [desde] para que queden en el mismo sitio de la imagen
 * con el recorte [hasta]. Grosores y escalas (fracción del lado menor) se ajustan al nuevo lado menor, en píxeles
 * de una imagen rotada [anchoRot]×[altoRot].
 */
fun remapearDecoraciones(
    lista: List<Decoracion>,
    desde: RecorteNormalizado,
    hasta: RecorteNormalizado,
    anchoRot: Int,
    altoRot: Int,
): List<Decoracion> {
    if (lista.isEmpty() || desde == hasta) return lista
    val wD = desde.ancho.coerceAtLeast(1e-4f)
    val hD = desde.alto.coerceAtLeast(1e-4f)
    val wH = hasta.ancho.coerceAtLeast(1e-4f)
    val hH = hasta.alto.coerceAtLeast(1e-4f)
    val w = anchoRot.coerceAtLeast(1).toFloat()
    val h = altoRot.coerceAtLeast(1).toFloat()
    val factor = min(wD * w, hD * h) / min(wH * w, hH * h)
    return transformarDecoraciones(lista, factorTamano = factor) { p ->
        Offset((desde.izq + p.x * wD - hasta.izq) / wH, (desde.arr + p.y * hD - hasta.arr) / hH)
    }
}

/**
 * Cambia el recorte de [edicion] (y, con [transformar], otros campos de la transformación que no rotan el cuadro)
 * reubicando sus decoraciones para que no se muevan sobre la imagen.
 */
fun conRecorteEdicion(
    edicion: EdicionImagen,
    recorte: RecorteNormalizado,
    anchoRot: Int,
    altoRot: Int,
    transformar: (TransformacionImagen) -> TransformacionImagen = { it },
): EdicionImagen {
    val t = edicion.transformacion
    return edicion.copy(
        transformacion = transformar(t).copy(recorte = recorte),
        decoraciones = remapearDecoraciones(edicion.decoraciones, t.recorte, recorte, anchoRot, altoRot),
    )
}

/**
 * Rota la edición completa 90° en sentido horario.
 * Como la matriz aplica `rotacion90` antes de `volteoHorizontal`, cuando ya hay volteo
 * `rot90_CW ∘ flipH = flipH ∘ rot90_CCW`, así que el paso de rotación se decrementa.
 * El recorte rota con el cuadro, así que las decoraciones (relativas al recorte) rotan igual.
 */
fun rotarEdicion90Horario(edicion: EdicionImagen): EdicionImagen {
    val t = edicion.transformacion
    val delta = if (t.volteoHorizontal) 3 else 1
    val nuevaRot = (t.rotacionNormalizada + delta) % 4
    return edicion.copy(
        transformacion = t.copy(
            rotacion90 = nuevaRot,
            recorte = rotarRecorte90Horario(t.recorte),
            // El borde derecho pasa abajo y el inferior a la izquierda.
            perspectivaH = -t.perspectivaV,
            perspectivaV = t.perspectivaH,
        ),
        decoraciones = rotarDecoraciones90Horario(edicion.decoraciones),
    )
}

/** Voltea la edición completa horizontalmente en las coordenadas visibles actuales. */
fun voltearEdicionHorizontal(edicion: EdicionImagen): EdicionImagen {
    val t = edicion.transformacion
    return edicion.copy(
        transformacion = t.copy(
            volteoHorizontal = !t.volteoHorizontal,
            recorte = voltearRecorteHorizontal(t.recorte),
            perspectivaH = -t.perspectivaH,
        ),
        decoraciones = voltearDecoracionesHorizontal(edicion.decoraciones),
    )
}

/** Factor de escala mínimo para que al rotar [grados] no queden esquinas vacías en [ancho]×[alto]. */
fun escalaEnderezado(ancho: Int, alto: Int, grados: Float): Float {
    if (ancho <= 0 || alto <= 0) return 1f
    val rad = abs(grados).coerceIn(0f, 45f) * PI / 180.0
    val c = cos(rad).toFloat()
    val s = sin(rad).toFloat()
    val aspectoMax = max(ancho.toFloat() / alto.toFloat(), alto.toFloat() / ancho.toFloat())
    return c + aspectoMax * s
}

/**
 * Ajusta [recorte] para cumplir [proporcion] en píxeles de una imagen [anchoImg]×[altoImg],
 * manteniendo el centro actual y encajando dentro de [0..1].
 */
fun ajustarRecorteAProporcion(
    recorte: RecorteNormalizado,
    proporcion: ProporcionRecorte,
    anchoImg: Int,
    altoImg: Int,
    vertical: Boolean = false,
    ratioPantalla: Float = 1f,
): RecorteNormalizado {
    if (anchoImg <= 0 || altoImg <= 0) return RecorteNormalizado()
    // ORIGINAL ocupa el cuadro completo (mismo ratio que la imagen rotada).
    if (proporcion == ProporcionRecorte.ORIGINAL) return RecorteNormalizado()
    val ratio = ratioEfectivo(proporcion, vertical, ratioPantalla, anchoImg.toFloat() / altoImg.toFloat())
        ?: return limitarRecorte(recorte)
    val limpio = limitarRecorte(recorte)
    val aspectoImg = anchoImg.toFloat() / altoImg.toFloat()
    // En coordenadas normalizadas: (anchoNorm * anchoImg) / (altoNorm * altoImg) = ratio => anchoNorm / altoNorm = ratio / aspectoImg.
    val ratioNorm = ratio / aspectoImg
    val cx = (limpio.izq + limpio.der) / 2f
    val cy = (limpio.arr + limpio.aba) / 2f

    var w = limpio.ancho
    var h = w / ratioNorm
    if (h > limpio.alto) {
        h = limpio.alto
        w = h * ratioNorm
    }
    // Asegurar tamaño mínimo respetando la proporción.
    val minW = max(MIN_TAMANO_RECORTE, MIN_TAMANO_RECORTE * ratioNorm)
    if (w < minW) {
        w = minW.coerceAtMost(1f)
        h = w / ratioNorm
    }
    if (h > 1f) {
        h = 1f
        w = h * ratioNorm
    }
    if (w > 1f) {
        w = 1f
        h = w / ratioNorm
    }
    val izq = (cx - w / 2f).coerceIn(0f, (1f - w).coerceAtLeast(0f))
    val arr = (cy - h / 2f).coerceIn(0f, (1f - h).coerceAtLeast(0f))
    return RecorteNormalizado(izq, arr, (izq + w).coerceAtMost(1f), (arr + h).coerceAtMost(1f))
}

/** Mueve un asidero del recorte por `(dx, dy)` normalizado respetando límites y [proporcion]. */
fun moverAsideroRecorte(
    recorte: RecorteNormalizado,
    asidero: AsideroRecorte,
    dx: Float,
    dy: Float,
    proporcion: ProporcionRecorte,
    anchoImg: Int,
    altoImg: Int,
    vertical: Boolean = false,
    ratioPantalla: Float = 1f,
): RecorteNormalizado {
    if (anchoImg <= 0 || altoImg <= 0) return recorte
    if (asidero == AsideroRecorte.CENTRO) {
        val w = recorte.ancho
        val h = recorte.alto
        val nIzq = (recorte.izq + dx).coerceIn(0f, (1f - w).coerceAtLeast(0f))
        val nArr = (recorte.arr + dy).coerceIn(0f, (1f - h).coerceAtLeast(0f))
        return RecorteNormalizado(nIzq, nArr, nIzq + w, nArr + h)
    }

    val ratio = ratioEfectivo(proporcion, vertical, ratioPantalla, anchoImg.toFloat() / altoImg.toFloat())
    if (ratio == null) {
        var izq = recorte.izq
        var arr = recorte.arr
        var der = recorte.der
        var aba = recorte.aba
        when (asidero) {
            AsideroRecorte.SUP_IZQ -> {
                izq = (izq + dx).coerceIn(0f, der - MIN_TAMANO_RECORTE)
                arr = (arr + dy).coerceIn(0f, aba - MIN_TAMANO_RECORTE)
            }
            AsideroRecorte.SUP_DER -> {
                der = (der + dx).coerceIn(izq + MIN_TAMANO_RECORTE, 1f)
                arr = (arr + dy).coerceIn(0f, aba - MIN_TAMANO_RECORTE)
            }
            AsideroRecorte.INF_IZQ -> {
                izq = (izq + dx).coerceIn(0f, der - MIN_TAMANO_RECORTE)
                aba = (aba + dy).coerceIn(arr + MIN_TAMANO_RECORTE, 1f)
            }
            AsideroRecorte.INF_DER -> {
                der = (der + dx).coerceIn(izq + MIN_TAMANO_RECORTE, 1f)
                aba = (aba + dy).coerceIn(arr + MIN_TAMANO_RECORTE, 1f)
            }
            AsideroRecorte.IZQUIERDA -> izq = (izq + dx).coerceIn(0f, der - MIN_TAMANO_RECORTE)
            AsideroRecorte.DERECHA -> der = (der + dx).coerceIn(izq + MIN_TAMANO_RECORTE, 1f)
            AsideroRecorte.ARRIBA -> arr = (arr + dy).coerceIn(0f, aba - MIN_TAMANO_RECORTE)
            AsideroRecorte.ABAJO -> aba = (aba + dy).coerceIn(arr + MIN_TAMANO_RECORTE, 1f)
            AsideroRecorte.CENTRO -> Unit
        }
        return RecorteNormalizado(izq, arr, der, aba)
    }

    // Con proporción fija: anclar la esquina/lado opuesto y calcular dimensiones compatibles.
    val ratioNorm = ratio / (anchoImg.toFloat() / altoImg.toFloat())
    val minW = max(MIN_TAMANO_RECORTE, MIN_TAMANO_RECORTE * ratioNorm)

    fun ajustarDesdeAncla(
        anclaX: Float,
        anclaY: Float,
        signoX: Int, // -1 hacia izquierda, +1 hacia derecha, 0 centrado
        signoY: Int, // -1 hacia arriba, +1 hacia abajo, 0 centrado
        wDeseado: Float,
        hDeseado: Float,
        guiarPorX: Boolean,
    ): RecorteNormalizado {
        val maxW = when {
            signoX < 0 -> anclaX
            signoX > 0 -> 1f - anclaX
            else -> 2f * min(anclaX, 1f - anclaX)
        }
        val maxH = when {
            signoY < 0 -> anclaY
            signoY > 0 -> 1f - anclaY
            else -> 2f * min(anclaY, 1f - anclaY)
        }
        val maxWPorH = maxH * ratioNorm
        val topeW = min(maxW, maxWPorH).coerceAtLeast(1e-3f)
        val w0 = if (guiarPorX) wDeseado else hDeseado * ratioNorm
        val w = w0.coerceIn(min(minW, topeW), topeW)
        val h = w / ratioNorm
        val izq = when {
            signoX < 0 -> anclaX - w
            signoX > 0 -> anclaX
            else -> anclaX - w / 2f
        }
        val arr = when {
            signoY < 0 -> anclaY - h
            signoY > 0 -> anclaY
            else -> anclaY - h / 2f
        }
        return RecorteNormalizado(
            izq.coerceIn(0f, 1f),
            arr.coerceIn(0f, 1f),
            (izq + w).coerceIn(0f, 1f),
            (arr + h).coerceIn(0f, 1f),
        )
    }

    return when (asidero) {
        AsideroRecorte.SUP_IZQ -> ajustarDesdeAncla(
            recorte.der, recorte.aba, -1, -1,
            recorte.der - (recorte.izq + dx), recorte.aba - (recorte.arr + dy),
            abs(dx) >= abs(dy),
        )
        AsideroRecorte.SUP_DER -> ajustarDesdeAncla(
            recorte.izq, recorte.aba, +1, -1,
            (recorte.der + dx) - recorte.izq, recorte.aba - (recorte.arr + dy),
            abs(dx) >= abs(dy),
        )
        AsideroRecorte.INF_IZQ -> ajustarDesdeAncla(
            recorte.der, recorte.arr, -1, +1,
            recorte.der - (recorte.izq + dx), (recorte.aba + dy) - recorte.arr,
            abs(dx) >= abs(dy),
        )
        AsideroRecorte.INF_DER -> ajustarDesdeAncla(
            recorte.izq, recorte.arr, +1, +1,
            (recorte.der + dx) - recorte.izq, (recorte.aba + dy) - recorte.arr,
            abs(dx) >= abs(dy),
        )
        AsideroRecorte.IZQUIERDA -> ajustarDesdeAncla(
            recorte.der, (recorte.arr + recorte.aba) / 2f, -1, 0,
            recorte.der - (recorte.izq + dx), recorte.alto, true,
        )
        AsideroRecorte.DERECHA -> ajustarDesdeAncla(
            recorte.izq, (recorte.arr + recorte.aba) / 2f, +1, 0,
            (recorte.der + dx) - recorte.izq, recorte.alto, true,
        )
        AsideroRecorte.ARRIBA -> ajustarDesdeAncla(
            (recorte.izq + recorte.der) / 2f, recorte.aba, 0, -1,
            recorte.ancho, recorte.aba - (recorte.arr + dy), false,
        )
        AsideroRecorte.ABAJO -> ajustarDesdeAncla(
            (recorte.izq + recorte.der) / 2f, recorte.arr, 0, +1,
            recorte.ancho, (recorte.aba + dy) - recorte.arr, false,
        )
        AsideroRecorte.CENTRO -> recorte
    }
}

private fun limitarRecorte(r: RecorteNormalizado): RecorteNormalizado {
    val izq = r.izq.coerceIn(0f, 1f - MIN_TAMANO_RECORTE)
    val arr = r.arr.coerceIn(0f, 1f - MIN_TAMANO_RECORTE)
    val der = r.der.coerceIn(izq + MIN_TAMANO_RECORTE, 1f)
    val aba = r.aba.coerceIn(arr + MIN_TAMANO_RECORTE, 1f)
    return RecorteNormalizado(izq, arr, der, aba)
}

/** Convierte un [recorte] normalizado (0..1) a píxeles reales de una imagen [ancho]×[alto]. */
fun rectPixelesDeRecorte(recorte: RecorteNormalizado, ancho: Int, alto: Int): RectEntero {
    if (ancho <= 0 || alto <= 0) return RectEntero(0, 0, 1, 1)
    val izq = (recorte.izq.coerceIn(0f, 1f) * ancho).roundToInt().coerceIn(0, ancho - 1)
    val arr = (recorte.arr.coerceIn(0f, 1f) * alto).roundToInt().coerceIn(0, alto - 1)
    val der = (recorte.der.coerceIn(0f, 1f) * ancho).roundToInt().coerceIn(izq + 1, ancho)
    val aba = (recorte.aba.coerceIn(0f, 1f) * alto).roundToInt().coerceIn(arr + 1, alto)
    return RectEntero(izq, arr, der, aba)
}

/**
 * Calcula `inSampleSize` (potencia de 2) para que al decodificar [ancho]×[alto] no se supere [maxPixeles].
 */
fun calcularInSampleSize(ancho: Int, alto: Int, maxPixeles: Long = MAX_PIXELES_SALIDA): Int {
    if (ancho <= 0 || alto <= 0) return 1
    var sample = 1
    while ((ancho.toLong() / sample) * (alto.toLong() / sample) > maxPixeles) {
        sample *= 2
    }
    return sample
}

/** Matriz identidad 4×5 (20 floats) para `ColorMatrix`. */
fun matrizIdentidad(): FloatArray = floatArrayOf(
    1f, 0f, 0f, 0f, 0f,
    0f, 1f, 0f, 0f, 0f,
    0f, 0f, 1f, 0f, 0f,
    0f, 0f, 0f, 1f, 0f,
)

/** Multiplica dos matrices de color 4×5 (`resultado = a * b`, es decir, aplica `b` y luego `a`). */
fun multiplicarMatricesColor(a: FloatArray, b: FloatArray): FloatArray {
    val out = FloatArray(20)
    for (fila in 0 until 4) {
        val f = fila * 5
        for (col in 0 until 4) {
            out[f + col] =
                a[f + 0] * b[0 + col] +
                a[f + 1] * b[5 + col] +
                a[f + 2] * b[10 + col] +
                a[f + 3] * b[15 + col]
        }
        out[f + 4] =
            a[f + 0] * b[4] +
            a[f + 1] * b[9] +
            a[f + 2] * b[14] +
            a[f + 3] * b[19] +
            a[f + 4]
    }
    return out
}

/** Interpola linealmente entre dos matrices 4×5 según [t] en [0, 1]. */
fun interpolarMatricesColor(desde: FloatArray, hasta: FloatArray, t: Float): FloatArray {
    val k = t.coerceIn(0f, 1f)
    return FloatArray(20) { i -> desde[i] + (hasta[i] - desde[i]) * k }
}

/** Matriz 4×5 base (intensidad 1.0) de un [FiltroImagen]. */
fun matrizBaseFiltro(filtro: FiltroImagen): FloatArray = when (filtro) {
    FiltroImagen.ORIGINAL -> matrizIdentidad()
    FiltroImagen.VIVIDO -> multiplicarMatricesColor(
        matrizContraste(0.15f),
        matrizSaturacion(0.45f),
    )
    FiltroImagen.CALIDO -> floatArrayOf(
        1.12f, 0f, 0f, 0f, 12f,
        0f, 1.04f, 0f, 0f, 6f,
        0f, 0f, 0.86f, 0f, -6f,
        0f, 0f, 0f, 1f, 0f,
    )
    FiltroImagen.FRIO -> floatArrayOf(
        0.88f, 0f, 0f, 0f, -6f,
        0f, 1.00f, 0f, 0f, 4f,
        0f, 0f, 1.16f, 0f, 14f,
        0f, 0f, 0f, 1f, 0f,
    )
    FiltroImagen.BLANCO_Y_NEGRO -> matrizSaturacion(-1f)
    FiltroImagen.SEPIA -> floatArrayOf(
        0.393f, 0.769f, 0.189f, 0f, 0f,
        0.349f, 0.686f, 0.168f, 0f, 0f,
        0.272f, 0.534f, 0.131f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
    FiltroImagen.VINTAGE -> floatArrayOf(
        0.92f, 0.14f, 0.04f, 0f, 14f,
        0.04f, 0.88f, 0.06f, 0f, 10f,
        0.02f, 0.08f, 0.72f, 0f, 18f,
        0f, 0f, 0f, 1f, 0f,
    )
    FiltroImagen.MATE -> floatArrayOf(
        0.90f, 0f, 0f, 0f, 22f,
        0f, 0.90f, 0f, 0f, 20f,
        0f, 0f, 0.92f, 0f, 24f,
        0f, 0f, 0f, 1f, 0f,
    )
    FiltroImagen.DRAMATICO -> multiplicarMatricesColor(
        matrizContraste(0.45f),
        matrizSaturacion(-0.35f),
    )
}

fun matrizBrillo(brillo: Float): FloatArray {
    val b = brillo.coerceIn(-1f, 1f) * 90f
    return floatArrayOf(
        1f, 0f, 0f, 0f, b,
        0f, 1f, 0f, 0f, b,
        0f, 0f, 1f, 0f, b,
        0f, 0f, 0f, 1f, 0f,
    )
}

fun matrizContraste(contraste: Float): FloatArray {
    val c = contraste.coerceIn(-1f, 1f)
    val escala = if (c >= 0f) 1f + c else 1f + c * 0.7f
    val tr = 128f * (1f - escala)
    return floatArrayOf(
        escala, 0f, 0f, 0f, tr,
        0f, escala, 0f, 0f, tr,
        0f, 0f, escala, 0f, tr,
        0f, 0f, 0f, 1f, 0f,
    )
}

fun matrizSaturacion(saturacion: Float): FloatArray {
    val s = (1f + saturacion.coerceIn(-1f, 1f)).coerceAtLeast(0f)
    val inv = 1f - s
    val rw = 0.213f * inv
    val gw = 0.715f * inv
    val bw = 0.072f * inv
    return floatArrayOf(
        rw + s, gw, bw, 0f, 0f,
        rw, gw + s, bw, 0f, 0f,
        rw, gw, bw + s, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
}

fun matrizCalidez(calidez: Float): FloatArray {
    val c = calidez.coerceIn(-1f, 1f)
    val r = (1f + c * 0.22f).coerceAtLeast(0.5f)
    val g = (1f + c * 0.04f).coerceAtLeast(0.5f)
    val b = (1f - c * 0.22f).coerceAtLeast(0.5f)
    return floatArrayOf(
        r, 0f, 0f, 0f, 0f,
        0f, g, 0f, 0f, 0f,
        0f, 0f, b, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
}

/**
 * Compone en una sola matriz 4×5 el filtro (interpolado por [intensidadFiltro]) y los ajustes
 * lineales de brillo, contraste, saturación y calidez.
 */
fun componerMatrizColor(
    filtro: FiltroImagen,
    intensidadFiltro: Float,
    ajustes: AjustesImagen,
): FloatArray {
    var m = if (filtro == FiltroImagen.ORIGINAL || intensidadFiltro <= 1e-3f) {
        matrizIdentidad()
    } else {
        interpolarMatricesColor(matrizIdentidad(), matrizBaseFiltro(filtro), intensidadFiltro)
    }
    if (abs(ajustes.brillo) >= 1e-3f) m = multiplicarMatricesColor(matrizBrillo(ajustes.brillo), m)
    if (abs(ajustes.contraste) >= 1e-3f) m = multiplicarMatricesColor(matrizContraste(ajustes.contraste), m)
    if (abs(ajustes.saturacion) >= 1e-3f) m = multiplicarMatricesColor(matrizSaturacion(ajustes.saturacion), m)
    if (abs(ajustes.calidez) >= 1e-3f) m = multiplicarMatricesColor(matrizCalidez(ajustes.calidez), m)
    return m
}

/** Tabla de desplazamiento de luminancia (256 entradas) para sombras (bajos) y realces (altos). */
fun tablaSombrasYRealces(sombras: Float, realces: Float): IntArray {
    val s = sombras.coerceIn(-1f, 1f)
    val r = realces.coerceIn(-1f, 1f)
    return IntArray(256) { lum ->
        val t = lum / 255f
        val pesoSombra = (1f - t) * (1f - t)
        val pesoRealce = t * t
        (s * 65f * pesoSombra + r * 65f * pesoRealce).roundToInt()
    }
}

/** Aplica sombras y realces in-place sobre un arreglo ARGB usando [tablaSombrasYRealces]. */
fun aplicarSombrasYRealces(pixeles: IntArray, sombras: Float, realces: Float) {
    if (abs(sombras) < 1e-3f && abs(realces) < 1e-3f) return
    val tabla = tablaSombrasYRealces(sombras, realces)
    for (i in pixeles.indices) {
        val c = pixeles[i]
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF
        val lum = (54 * r + 183 * g + 19 * b) shr 8
        val d = tabla[lum]
        if (d != 0) {
            val nr = (r + d).coerceIn(0, 255)
            val ng = (g + d).coerceIn(0, 255)
            val nb = (b + d).coerceIn(0, 255)
            pixeles[i] = (c and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
        }
    }
}

/** Construye el nombre de copia con sufijo `_editado`, conservando o sustituyendo la extensión. */
fun nombreConSufijoEditado(nombreOriginal: String, extensionDestino: String? = null): String {
    val limpio = nombreOriginal.trim().ifBlank { "imagen" }
    val punto = limpio.lastIndexOf('.')
    val base = if (punto > 0) limpio.substring(0, punto) else limpio
    val extOrig = if (punto > 0 && punto < limpio.lastIndex) limpio.substring(punto + 1) else ""
    val ext = extensionDestino?.trimStart('.')?.takeIf { it.isNotBlank() } ?: extOrig
    val stem = if (base.endsWith("_editado")) base else "${base}_editado"
    return if (ext.isNotEmpty()) "$stem.$ext" else stem
}

/** Edición guardada sobre el original (edición no destructiva): parámetros y escala de salida. */
data class EdicionGuardada(val edicion: EdicionImagen, val escala: Float = 1f)

/**
 * Parámetros de edición en JSON, para reabrir una foto editada sobre su original (como la Galería Samsung).
 * [decodificar] devuelve null si el texto no es válido o es de otra versión: entonces se edita el archivo actual.
 */
object ParametrosEdicion {
    private const val VERSION = 1

    fun codificar(g: EdicionGuardada): String = buildJsonObject {
        val e = g.edicion
        val t = e.transformacion
        put("v", VERSION)
        put("escala", g.escala)
        putJsonObject("t") {
            put("rot", t.rotacion90)
            put("volteo", t.volteoHorizontal)
            put("enderezado", t.enderezadoGrados)
            putJsonArray("recorte") { add(t.recorte.izq); add(t.recorte.arr); add(t.recorte.der); add(t.recorte.aba) }
            put("proporcion", t.proporcion.name)
            put("vertical", t.vertical)
            put("ph", t.perspectivaH)
            put("pv", t.perspectivaV)
        }
        put("filtro", e.filtro.name)
        put("intensidad", e.intensidadFiltro)
        putJsonObject("tono") { e.tono.valores.forEach { (k, v) -> put(k.name, v) } }
        e.colorPuntual?.let { putJsonObject("puntual") { put("tono", it.tono); put("tolerancia", it.tolerancia) } }
        putJsonArray("deco") { e.decoraciones.forEach { add(deco(it)) } }
    }.toString()

    fun decodificar(texto: String): EdicionGuardada? = runCatching {
        val o = Json.parseToJsonElement(texto).jsonObject
        if (o.int("v") != VERSION) return null
        val t = o.getValue("t").jsonObject
        val r = t.getValue("recorte").jsonArray.map { it.jsonPrimitive.float }
        val transformacion = TransformacionImagen(
            rotacion90 = t.int("rot"),
            volteoHorizontal = t.bool("volteo"),
            enderezadoGrados = t.float("enderezado"),
            recorte = RecorteNormalizado(r[0], r[1], r[2], r[3]),
            proporcion = ProporcionRecorte.valueOf(t.str("proporcion")),
            vertical = t.bool("vertical"),
            perspectivaH = t.float("ph"),
            perspectivaV = t.float("pv"),
        )
        val tono = TonoGalaxy(o.getValue("tono").jsonObject.map { (k, v) -> AjusteTono.valueOf(k) to v.jsonPrimitive.int }.toMap())
        val puntual = o["puntual"]?.jsonObject?.let { ColorPuntualImagen(it.float("tono"), it.float("tolerancia")) }
        val decoraciones = o.getValue("deco").jsonArray.map { deco(it.jsonObject) }
        EdicionGuardada(
            EdicionImagen(
                transformacion = transformacion,
                filtro = FiltroGalaxy.valueOf(o.str("filtro")),
                intensidadFiltro = o.float("intensidad"),
                tono = tono,
                colorPuntual = puntual,
                decoraciones = decoraciones,
            ),
            o.float("escala"),
        )
    }.getOrNull()

    private fun JsonObject.str(k: String) = getValue(k).jsonPrimitive.content
    private fun JsonObject.int(k: String) = getValue(k).jsonPrimitive.int
    private fun JsonObject.long(k: String) = getValue(k).jsonPrimitive.long
    private fun JsonObject.float(k: String) = getValue(k).jsonPrimitive.float
    private fun JsonObject.bool(k: String) = getValue(k).jsonPrimitive.boolean
    private fun JsonObject.offset(k: String) = getValue(k).jsonArray.let { Offset(it[0].jsonPrimitive.float, it[1].jsonPrimitive.float) }

    private fun deco(d: Decoracion): JsonObject = buildJsonObject {
        put("id", d.id)
        when (d) {
            is TrazoDeco -> {
                put("k", "trazo"); put("h", d.herramienta.name); put("color", d.color); put("grosor", d.grosor)
                putJsonArray("p") { d.puntos.forEach { add(it.x); add(it.y) } }
            }
            is StickerDeco -> {
                put("k", "sticker"); put("emoji", d.emoji); putJsonArray("c") { add(d.centro.x); add(d.centro.y) }
                put("escala", d.escala); put("rot", d.rotacion)
            }
            is TextoDeco -> {
                put("k", "texto"); put("texto", d.texto); put("color", d.color); put("fondo", d.conFondo)
                putJsonArray("c") { add(d.centro.x); add(d.centro.y) }
                put("escala", d.escala); put("rot", d.rotacion)
            }
        }
    }

    private fun deco(o: JsonObject): Decoracion = when (o.str("k")) {
        "trazo" -> TrazoDeco(
            o.long("id"), HerramientaDibujo.valueOf(o.str("h")), o.int("color"), o.float("grosor"),
            o.getValue("p").jsonArray.map { it.jsonPrimitive.float }.chunked(2) { Offset(it[0], it[1]) },
        )
        "sticker" -> StickerDeco(o.long("id"), o.str("emoji"), o.offset("c"), o.float("escala"), o.float("rot"))
        "texto" -> TextoDeco(
            o.long("id"), o.str("texto"), o.int("color"), o.bool("fondo"), o.offset("c"), o.float("escala"), o.float("rot"),
        )
        else -> error("decoración desconocida")
    }
}

// ---- Recorte con marco fijo y centrado: lo que se mueve es la imagen ----

/**
 * Dónde se dibuja la imagen completa (rectángulo de pantalla) para que la zona [vista] llene el marco centrado:
 * el marco es la mayor caja con la proporción de [vista] (en píxeles de una imagen [anchoImg]×[altoImg]) que cabe en el lienzo.
 * El recorte guardado sigue midiéndose sobre la imagen; esto solo deriva la vista.
 */
fun marcoVistaRecorte(lienzoW: Float, lienzoH: Float, vista: RecorteNormalizado, anchoImg: Int, altoImg: Int): Marco {
    if (anchoImg <= 0 || altoImg <= 0 || lienzoW <= 0f || lienzoH <= 0f || vista.ancho <= 0f || vista.alto <= 0f) {
        return Marco(0f, 0f, 0f, 0f)
    }
    val caja = marcoAjustado(lienzoW, lienzoH, (vista.ancho * anchoImg * 1000f).roundToInt().coerceAtLeast(1), (vista.alto * altoImg * 1000f).roundToInt().coerceAtLeast(1))
    val w = caja.ancho / vista.ancho
    val h = caja.alto / vista.alto
    return Marco(caja.x - vista.izq * w, caja.y - vista.arr * h, w, h)
}

/** Arrastrar la imagen [dx],[dy] (fracción de la imagen, hacia donde va el dedo): el recorte va al revés y nunca sale de la imagen. */
fun desplazarRecorteConImagen(r: RecorteNormalizado, dx: Float, dy: Float): RecorteNormalizado {
    val izq = (r.izq - dx).coerceIn(0f, (1f - r.ancho).coerceAtLeast(0f))
    val arr = (r.arr - dy).coerceIn(0f, (1f - r.alto).coerceAtLeast(0f))
    return RecorteNormalizado(izq, arr, izq + r.ancho, arr + r.alto)
}

/**
 * Pinch: [zoom] > 1 acerca la imagen (recorte menor), < 1 la aleja hasta cubrir la imagen entera.
 * Conserva proporción y centro (ajustado para no salir de la imagen) y respeta el tamaño mínimo.
 */
fun escalarRecorteConImagen(r: RecorteNormalizado, zoom: Float): RecorteNormalizado {
    if (zoom <= 0f || r.ancho <= 0f || r.alto <= 0f) return r
    var f = 1f / zoom
    f = f.coerceAtMost(1f / max(r.ancho, r.alto))                       // no más grande que la imagen
    f = f.coerceAtLeast(MIN_TAMANO_RECORTE / min(r.ancho, r.alto))       // ni menor que el mínimo
    val w = r.ancho * f
    val h = r.alto * f
    val cx = (r.izq + r.der) / 2f
    val cy = (r.arr + r.aba) / 2f
    val izq = (cx - w / 2f).coerceIn(0f, (1f - w).coerceAtLeast(0f))
    val arr = (cy - h / 2f).coerceIn(0f, (1f - h).coerceAtLeast(0f))
    return RecorteNormalizado(izq, arr, izq + w, arr + h)
}
