package com.ojitos369.lumaloop.editor.logica

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.media3.common.Effect
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.SingleColorLut
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class FiltroGalaxy(val etiqueta: String) {
    ORIGINAL("Original"), PELICULA_CLASICA("Película clásica"), CRISTAL("Cristal"), BLANCO("Blanco"),
    PELICULA_POP("Película pop"), PELICULA_AURA("Película aura"), PELICULA_RETRO("Película retro"),
    RAYO_DE_SOL("Rayo de sol"), PELICULA_CINEMATICA("Película cinemática"), PELICULA_MODERNA("Película moderna"),
    PELICULA_VIVIDA("Película vívida"), AMANECER("Amanecer"), MONOTONO("Monotono"), PELICULA_NOIR("Película noir")
}

enum class AjusteTono(val etiqueta: String) {
    BALANCE_LUZ("Balance de luz"), BRILLO("Brillo"), EXPOSICION("Exposición"),
    CONTRASTE("Contraste"), REALCES("Realces"), SOMBRAS("Sombras"),
    SATURACION("Saturación"), TINTE("Tinte"), TEMPERATURA("Temperatura"),
    NITIDEZ("Nitidez"), DEFINICION("Definición")
}

data class TonoGalaxy(val valores: Map<AjusteTono, Int> = emptyMap()) {
    operator fun get(a: AjusteTono): Int = valores[a] ?: 0
    fun con(a: AjusteTono, v: Int) = copy(valores = valores + (a to v.coerceIn(-100, 100)))
    val esIdentidad: Boolean get() = valores.values.all { it == 0 }
}

/**
 * Motor de color calibrado con LUTs 3D de 17^3 medidas en Galería Samsung.
 *
 * Orden de composición: primero los ajustes de tono no espaciales (interpolando linealmente entre
 * LUTs vecinas en {-100, -50, 0, 50, 100}), después el filtro [FiltroGalaxy] mezclado con la entrada
 * según `intensidad` (0..1), luego nitidez/definición en foto y finalmente el grano monocromo en
 * foto para Película retro, Película cinemática y Película noir.
 *
 * En video ([efectosVideo]) el grano no aplica y nitidez/definición se omiten; la composición
 * tono→filtro se hornea en un único [SingleColorLut] 3D de 33^3.
 */
object ColorGalaxy {
    private const val LUT_LADO = 17
    private const val LUT_BYTES = LUT_LADO * LUT_LADO * LUT_LADO * 3
    private const val SEMILLA_GRANO = 0x517CC1B7
    private const val ESCALA_GRANO = 8.3773504f // 3.8 * 0.9 * sqrt(6) para std ~ 3.8 tras filtro 2D (1, 1/3)

    // Nodos exactos de entrada usados en calib_cubo.png: round(i * 255 / 16)
    private val NODOS = IntArray(LUT_LADO) { i -> (i * 255f / 16f).roundToInt() }
    private val NODO_IDX = IntArray(256) { c ->
        var i = 0
        while (i < 15 && c >= NODOS[i + 1]) i++
        i
    }
    private val NODO_FRAC = FloatArray(256) { c ->
        val i = NODO_IDX[c]
        (c - NODOS[i]).toFloat() / (NODOS[i + 1] - NODOS[i]).toFloat()
    }

    private val ajustesLut = listOf(
        AjusteTono.BALANCE_LUZ, AjusteTono.BRILLO, AjusteTono.EXPOSICION,
        AjusteTono.CONTRASTE, AjusteTono.REALCES, AjusteTono.SOMBRAS,
        AjusteTono.SATURACION, AjusteTono.TINTE, AjusteTono.TEMPERATURA,
    )

    private class Cube(bytes: ByteArray) {
        val data = FloatArray(LUT_BYTES) { (bytes[it].toInt() and 255).toFloat() }

        fun sample(r: Int, g: Int, b: Int): Int {
            val rc = r.coerceIn(0, 255)
            val gc = g.coerceIn(0, 255)
            val bc = b.coerceIn(0, 255)
            val x0 = NODO_IDX[rc]; val fx = NODO_FRAC[rc]
            val y0 = NODO_IDX[gc]; val fy = NODO_FRAC[gc]
            val z0 = NODO_IDX[bc]; val fz = NODO_FRAC[bc]

            val i000 = ((z0 * 17 + y0) * 17 + x0) * 3
            val i100 = i000 + 3
            val i010 = i000 + 51
            val i110 = i010 + 3
            val i001 = i000 + 867
            val i101 = i001 + 3
            val i011 = i001 + 51
            val i111 = i011 + 3

            val fx1 = 1f - fx; val fy1 = 1f - fy; val fz1 = 1f - fz
            val w000 = fx1 * fy1 * fz1; val w100 = fx * fy1 * fz1
            val w010 = fx1 * fy * fz1; val w110 = fx * fy * fz1
            val w001 = fx1 * fy1 * fz; val w101 = fx * fy1 * fz
            val w011 = fx1 * fy * fz; val w111 = fx * fy * fz

            val d = data
            val rr = (d[i000] * w000 + d[i100] * w100 + d[i010] * w010 + d[i110] * w110 +
                d[i001] * w001 + d[i101] * w101 + d[i011] * w011 + d[i111] * w111 + 0.5f).toInt().coerceIn(0, 255)
            val gg = (d[i000 + 1] * w000 + d[i100 + 1] * w100 + d[i010 + 1] * w010 + d[i110 + 1] * w110 +
                d[i001 + 1] * w001 + d[i101 + 1] * w101 + d[i011 + 1] * w011 + d[i111 + 1] * w111 + 0.5f).toInt().coerceIn(0, 255)
            val bb = (d[i000 + 2] * w000 + d[i100 + 2] * w100 + d[i010 + 2] * w010 + d[i110 + 2] * w110 +
                d[i001 + 2] * w001 + d[i101 + 2] * w101 + d[i011 + 2] * w011 + d[i111 + 2] * w111 + 0.5f).toInt().coerceIn(0, 255)
            return -0x1000000 or (rr shl 16) or (gg shl 8) or bb
        }
    }

    private class PasoTono(val lo: Cube?, val hi: Cube?, val t: Float)

    @Volatile private var appContext: Context? = null
    private val cubes = ConcurrentHashMap<String, Cube>()

    /** Configura el contexto de aplicación para cargar los `.lut` de `assets/color/`. */
    fun inicializar(context: Context) {
        appContext = context.applicationContext
    }

    /** Inyecta en caché una LUT 17^3 por clave (ej. `"pelicula_clasica"` o `"tono/brillo_50"`). */
    fun cargarLut(nombre: String, bytes: ByteArray) {
        require(bytes.size == LUT_BYTES) { "LUT debe medir $LUT_BYTES bytes (recibido ${bytes.size})" }
        val clave = nombre.removePrefix("color/").removeSuffix(".lut")
        cubes[clave] = Cube(bytes)
    }

    private fun contextoAndroid(): Context? {
        appContext?.let { return it }
        val ctx = runCatching {
            Class.forName("android.app.ActivityThread")
                .getMethod("currentApplication")
                .invoke(null) as? Context
        }.getOrNull()?.applicationContext
        if (ctx != null) appContext = ctx
        return ctx
    }

    private fun leerBytesAsset(clave: String): ByteArray? {
        val rel = "color/$clave.lut"
        contextoAndroid()?.let { ctx ->
            runCatching { ctx.assets.open(rel).use { it.readBytes() } }.getOrNull()?.let { return it }
        }
        ColorGalaxy::class.java.getResourceAsStream("/$rel")?.use { return it.readBytes() }
        for (base in arrayOf("src/main/assets", "app/src/main/assets", "app/app/src/main/assets")) {
            val f = File(base, rel)
            if (f.isFile) return runCatching { f.readBytes() }.getOrNull()
        }
        return null
    }

    private fun cube(nombre: String, tono: Boolean = false): Cube? {
        val clave = if (tono) "tono/$nombre" else nombre
        cubes[clave]?.let { return it }
        if (tono) cubes[nombre]?.let { return it }
        val bytes = leerBytesAsset(clave) ?: return null
        if (bytes.size != LUT_BYTES) return null
        val creado = Cube(bytes)
        return cubes.putIfAbsent(clave, creado) ?: creado
    }

    private fun slug(s: String) = s.lowercase(Locale.ROOT)

    private fun lerpColor(a: Int, b: Int, t: Float, alphaDe: Int = a): Int {
        val t1 = 1f - t
        val r = (((a ushr 16) and 255) * t1 + ((b ushr 16) and 255) * t + 0.5f).toInt().coerceIn(0, 255)
        val g = (((a ushr 8) and 255) * t1 + ((b ushr 8) and 255) * t + 0.5f).toInt().coerceIn(0, 255)
        val bl = ((a and 255) * t1 + (b and 255) * t + 0.5f).toInt().coerceIn(0, 255)
        return (alphaDe and -0x1000000) or (r shl 16) or (g shl 8) or bl
    }

    /**
     * Resuelve los pasos de tono cubiertos por LUTs y deja en el segundo elemento cualquier
     * ajuste no espacial cuya LUT falte (para conservar su fórmula de respaldo).
     */
    private fun resolverTono(tono: TonoGalaxy): Pair<List<PasoTono>, TonoGalaxy> {
        if (tono.esIdentidad) return emptyList<PasoTono>() to TonoGalaxy()
        val pasos = ArrayList<PasoTono>(4)
        var respaldo = TonoGalaxy()
        for (a in ajustesLut) {
            val v = tono[a]
            if (v == 0) continue
            val (loVal, hiVal, t) = when {
                v <= -50 -> Triple(-100, -50, (v + 100) / 50f)
                v < 0 -> Triple(-50, 0, (v + 50) / 50f)
                v <= 50 -> Triple(0, 50, v / 50f)
                else -> Triple(50, 100, (v - 50) / 50f)
            }
            val pref = slug(a.name)
            val loCube = if (loVal == 0) null else cube("${pref}_$loVal", tono = true)
            val hiCube = if (hiVal == 0) null else cube("${pref}_$hiVal", tono = true)
            val faltaLo = loVal != 0 && loCube == null
            val faltaHi = hiVal != 0 && hiCube == null
            if (faltaLo || faltaHi) {
                respaldo = respaldo.con(a, v)
            } else {
                pasos.add(PasoTono(loCube, hiCube, t))
            }
        }
        return pasos to respaldo
    }

    private fun aplicarPasos(c: Int, pasos: List<PasoTono>, filtroCube: Cube?, intensidad: Float): Int {
        var out = c
        for (i in 0 until pasos.size) {
            val p = pasos[i]
            val r = (out ushr 16) and 255
            val g = (out ushr 8) and 255
            val b = out and 255
            val lo = p.lo; val hi = p.hi; val t = p.t
            out = when {
                lo != null && hi != null -> when {
                    t <= 0f -> lo.sample(r, g, b)
                    t >= 1f -> hi.sample(r, g, b)
                    else -> lerpColor(lo.sample(r, g, b), hi.sample(r, g, b), t, out)
                }
                lo != null -> {
                    if (t >= 1f) out else lerpColor(lo.sample(r, g, b), out, t, out)
                }
                hi != null -> {
                    if (t <= 0f) out else lerpColor(out, hi.sample(r, g, b), t, out)
                }
                else -> out
            }
        }
        if (filtroCube != null) {
            val amount = intensidad.coerceIn(0f, 1f)
            if (amount > 0f) {
                val mapped = filtroCube.sample((out ushr 16) and 255, (out ushr 8) and 255, out and 255)
                out = if (amount >= 1f) (out and -0x1000000) or (mapped and 0xFFFFFF) else lerpColor(out, mapped, amount, out)
            }
        }
        return out
    }

    private fun tieneGrano(filtro: FiltroGalaxy): Boolean =
        filtro == FiltroGalaxy.PELICULA_RETRO ||
            filtro == FiltroGalaxy.PELICULA_CINEMATICA ||
            filtro == FiltroGalaxy.PELICULA_NOIR

    private fun aplicarGranoMonocromo(pixeles: IntArray, ancho: Int, alto: Int, intensidad: Float) {
        val amount = intensidad.coerceIn(0f, 1f)
        if (amount <= 0f) return
        val escala = ESCALA_GRANO * amount
        val filaAnterior = FloatArray(ancho)
        for (y in 0 until alto) {
            var prevU = 0f
            var prevTop = 0f
            val rowOff = y * ancho
            for (x in 0 until ancho) {
                var h = x * 374761393 + y * 668265263 + SEMILLA_GRANO
                h = (h xor (h ushr 13)) * 1274126177
                h = h xor (h ushr 16)
                val a = (h and 0xFFFF) / 65535f - 0.5f
                val b = ((h ushr 16) and 0xFFFF) / 65535f - 0.5f
                val u = (a + b) * escala
                val top = filaAnterior[x]
                val g = u + (1f / 3f) * (prevU + top) + (1f / 9f) * prevTop
                prevTop = top
                filaAnterior[x] = u
                prevU = u
                val d = g.roundToInt()
                if (d != 0) {
                    val idx = rowOff + x
                    val c = pixeles[idx]
                    val nr = (((c ushr 16) and 255) + d).coerceIn(0, 255)
                    val ng = (((c ushr 8) and 255) + d).coerceIn(0, 255)
                    val nb = ((c and 255) + d).coerceIn(0, 255)
                    pixeles[idx] = (c and -0x1000000) or (nr shl 16) or (ng shl 8) or nb
                }
            }
        }
    }

    private fun mat(a: Float = 1f, b: Float = 0f, c: Float = 0f, d: Float = 0f, e: Float = 0f,
                    f: Float = 0f, g: Float = 1f, h: Float = 0f, i: Float = 0f, j: Float = 0f,
                    k: Float = 0f, l: Float = 0f, m: Float = 1f, n: Float = 0f, o: Float = 0f) =
        floatArrayOf(a, b, c, d, e, f, g, h, i, j, k, l, m, n, o, 0f, 0f, 0f, 1f, 0f)

    private val filtros = mapOf(
        FiltroGalaxy.PELICULA_CLASICA to mat(1.04f, .02f, 0f, 0f, 5f, .01f, .98f, 0f, 0f, 3f, 0f, .02f, .88f, 0f, 1f),
        FiltroGalaxy.CRISTAL to mat(.96f, 0f, 0f, 0f, 5f, 0f, 1f, 0f, 0f, 3f, 0f, 0f, 1.08f, 0f, 8f),
        FiltroGalaxy.BLANCO to mat(1.03f, 0f, 0f, 0f, 14f, 0f, 1.03f, 0f, 0f, 14f, 0f, 0f, 1.03f, 0f, 14f),
        FiltroGalaxy.PELICULA_POP to matrizContraste(.24f).let { multiplicarMatricesColor(it, matrizSaturacion(.38f)) },
        FiltroGalaxy.PELICULA_AURA to mat(1.04f, 0f, 0f, 0f, 4f, 0f, .97f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 2f),
        FiltroGalaxy.PELICULA_RETRO to mat(1.05f, .02f, 0f, 0f, 7f, .02f, 1f, 0f, 0f, 4f, .01f, .04f, .84f, 0f, 1f),
        FiltroGalaxy.RAYO_DE_SOL to mat(1.08f, 0f, 0f, 0f, 7f, .01f, 1.02f, 0f, 0f, 2f, 0f, 0f, .88f, 0f, -2f),
        FiltroGalaxy.PELICULA_CINEMATICA to matrizContraste(.16f),
        FiltroGalaxy.PELICULA_MODERNA to matrizContraste(.17f).let { multiplicarMatricesColor(it, matrizSaturacion(-.16f)) },
        FiltroGalaxy.PELICULA_VIVIDA to matrizSaturacion(.55f),
        FiltroGalaxy.AMANECER to mat(1.05f, 0f, 0f, 0f, 8f, 0f, .98f, 0f, 0f, 2f, 0f, 0f, .96f, 0f, 2f),
        FiltroGalaxy.MONOTONO to matrizSaturacion(-1f),
        FiltroGalaxy.PELICULA_NOIR to multiplicarMatricesColor(matrizContraste(.46f), matrizSaturacion(-1f))
    )

    fun matriz(filtro: FiltroGalaxy, intensidad: Float, tono: TonoGalaxy): FloatArray {
        val t = intensidad.coerceIn(0f, 1f)
        var out = interpolarMatricesColor(matrizIdentidad(), filtros[filtro] ?: matrizIdentidad(), t)
        fun combine(v: Int, make: (Float) -> FloatArray) { if (v != 0) out = multiplicarMatricesColor(make(v / 100f), out) }
        combine(tono[AjusteTono.BRILLO]) { matrizBrillo(it) }
        combine(tono[AjusteTono.EXPOSICION]) { matrizBrillo(it * .85f) }
        combine(tono[AjusteTono.CONTRASTE]) { matrizContraste(it) }
        combine(tono[AjusteTono.SATURACION]) { matrizSaturacion(it) }
        combine(tono[AjusteTono.TEMPERATURA]) { matrizCalidez(it) }
        combine(tono[AjusteTono.TINTE]) { x -> mat(1f, 0f, .08f * x, 0f, 0f, -.04f * x, 1f, 0f, 0f, 0f, .08f * x, 0f, 1f, 0f, 0f) }
        return out
    }

    /**
     * Núcleo sobre ARGB [IntArray].
     *
     * Compone primero los ajustes de tono (LUTs 3D interpoladas entre 0, ±50, ±100) y después el
     * filtro (LUT 3D mezclada con la entrada por `intensidad`); a continuación aplica nitidez/definición
     * espacial y finalmente grano monocromo determinista si el filtro lo lleva.
     */
    fun procesarPixeles(pixeles: IntArray, ancho: Int, alto: Int, filtro: FiltroGalaxy, intensidad: Float, tono: TonoGalaxy) {
        require(ancho > 0 && alto > 0 && pixeles.size >= ancho * alto)
        val amount = intensidad.coerceIn(0f, 1f)
        if (tono.esIdentidad && (filtro == FiltroGalaxy.ORIGINAL || amount <= 0f)) return

        val (pasosTono, tonoRespaldo) = resolverTono(tono)
        val filtroCube = if (filtro == FiltroGalaxy.ORIGINAL || amount <= 0f) null else cube(slug(filtro.name))
        val filtroRespaldo = if (filtro != FiltroGalaxy.ORIGINAL && amount > 0f && filtroCube == null) filtro else FiltroGalaxy.ORIGINAL

        val n = min(pixeles.size, ancho * alto)
        val usarRespaldo = filtroRespaldo != FiltroGalaxy.ORIGINAL ||
            ajustesLut.any { tonoRespaldo[it] != 0 }

        if (!usarRespaldo) {
            if (pasosTono.isNotEmpty() || filtroCube != null) {
                for (p in 0 until n) {
                    pixeles[p] = aplicarPasos(pixeles[p], pasosTono, filtroCube, amount)
                }
            }
        } else {
            val matrix = matriz(filtroRespaldo, amount, tonoRespaldo)
            val delta = deltas(filtroRespaldo, amount, tonoRespaldo)
            for (p in 0 until n) {
                val base = if (pasosTono.isNotEmpty() || filtroCube != null) {
                    aplicarPasos(pixeles[p], pasosTono, filtroCube, amount)
                } else {
                    pixeles[p]
                }
                val r = (base ushr 16) and 255
                val g = (base ushr 8) and 255
                val b = base and 255
                val rr = ((matrix[0] * r + matrix[1] * g + matrix[2] * b + matrix[4]).roundToInt()).coerceIn(0, 255)
                val gg = ((matrix[5] * r + matrix[6] * g + matrix[7] * b + matrix[9]).roundToInt()).coerceIn(0, 255)
                val bb = ((matrix[10] * r + matrix[11] * g + matrix[12] * b + matrix[14]).roundToInt()).coerceIn(0, 255)
                val lum = (54 * rr + 183 * gg + 19 * bb) shr 8
                pixeles[p] = (base and -0x1000000) or
                    ((rr + delta[0][lum]).coerceIn(0, 255) shl 16) or
                    ((gg + delta[1][lum]).coerceIn(0, 255) shl 8) or
                    (bb + delta[2][lum]).coerceIn(0, 255)
            }
        }

        aplicarEnfoque(pixeles, ancho, alto, tono[AjusteTono.NITIDEZ], tono[AjusteTono.DEFINICION])
        if (amount > 0f && tieneGrano(filtro)) {
            aplicarGranoMonocromo(pixeles, ancho, alto, amount)
        }
    }

    private fun curva(f: FiltroGalaxy, intensidad: Float, t: TonoGalaxy): IntArray {
        val amount = intensidad.coerceIn(0f, 1f)
        val balance = t[AjusteTono.BALANCE_LUZ] / 100f
        val shadows = t[AjusteTono.SOMBRAS] / 100f
        val highlights = t[AjusteTono.REALCES] / 100f
        val nonlinear = f == FiltroGalaxy.PELICULA_CLASICA || f == FiltroGalaxy.PELICULA_RETRO ||
            f == FiltroGalaxy.PELICULA_CINEMATICA || f == FiltroGalaxy.MONOTONO || f == FiltroGalaxy.PELICULA_NOIR
        return IntArray(256) { x ->
            val z = x / 255f
            var y = z
            y += balance * (.22f * (1 - z).pow(2) - .16f * z.pow(2))
            y += shadows * .28f * (1 - z).pow(2) + highlights * .28f * z.pow(2)
            when (f) {
                FiltroGalaxy.PELICULA_CLASICA -> y += amount * .075f * (1 - z)
                FiltroGalaxy.PELICULA_RETRO -> y += amount * .025f * (1 - z)
                FiltroGalaxy.PELICULA_CINEMATICA -> y += amount * .025f * (z - .5f)
                FiltroGalaxy.MONOTONO -> Unit
                FiltroGalaxy.PELICULA_NOIR -> y += amount * ((y - .5f) * .28f)
                else -> Unit
            }
            if (!nonlinear) y = z + (y - z)
            (y.coerceIn(0f, 1f) * 255f).roundToInt()
        }
    }

    private fun deltas(filtro: FiltroGalaxy, intensidad: Float, tono: TonoGalaxy): Array<IntArray> {
        val amount = intensidad.coerceIn(0f, 1f)
        val curve = curva(filtro, intensidad, tono)
        val out = Array(3) { IntArray(256) }
        for (lum in 0..255) {
            val d = curve[lum] - lum
            val shadow = ((1f - lum / 255f).coerceIn(0f, 1f)).pow(2) * amount
            val highlight = (lum / 255f).pow(2) * amount
            val tint = when (filtro) {
                FiltroGalaxy.PELICULA_CINEMATICA -> intArrayOf((-12 * shadow + 12 * highlight).roundToInt(), (5 * shadow + 3 * highlight).roundToInt(), (14 * shadow - 10 * highlight).roundToInt())
                FiltroGalaxy.PELICULA_RETRO -> intArrayOf((-5 * shadow + 5 * highlight).roundToInt(), (9 * shadow + 2 * highlight).roundToInt(), (-7 * shadow - 3 * highlight).roundToInt())
                FiltroGalaxy.PELICULA_AURA, FiltroGalaxy.AMANECER -> intArrayOf((3 * highlight).roundToInt(), 0, 0)
                FiltroGalaxy.RAYO_DE_SOL -> intArrayOf((5 * highlight).roundToInt(), (2 * highlight).roundToInt(), (-5 * highlight).roundToInt())
                else -> intArrayOf(0, 0, 0)
            }
            for (ch in 0..2) out[ch][lum] = d + tint[ch]
        }
        return out
    }

    private fun aplicarEnfoque(px: IntArray, w: Int, h: Int, nit: Int, def: Int) {
        if ((nit == 0 && def == 0) || w < 3 || h < 3) return
        val src = px.copyOf(w * h)
        val amount = (nit + def) * .0025f
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x; val c = src[i]; var out = c and -0x1000000
            for (shift in intArrayOf(16, 8, 0)) {
                val center = (c ushr shift) and 255
                val avg = ((src[i - 1] ushr shift and 255) + (src[i + 1] ushr shift and 255) +
                    (src[i - w] ushr shift and 255) + (src[i + w] ushr shift and 255)) / 4
                out = out or ((center + (center - avg) * amount).roundToInt().coerceIn(0, 255) shl shift)
            }
            px[i] = out
        }
    }

    /**
     * Aplica filtro y tono a un [Bitmap] ARGB_8888 (composición tono → filtro → nitidez/definición → grano).
     * Devuelve un nuevo bitmap sin modificar [bmp].
     */
    fun aplicar(bmp: Bitmap, filtro: FiltroGalaxy, intensidad: Float, tono: TonoGalaxy): Bitmap {
        val out = bmp.copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(out.width * out.height)
        out.getPixels(pixels, 0, out.width, 0, 0, out.width, out.height)
        procesarPixeles(pixels, out.width, out.height, filtro, intensidad, tono)
        out.setPixels(pixels, 0, out.width, 0, 0, out.width, out.height)
        return out
    }

    fun tonoAutomatico(muestra: Bitmap): TonoGalaxy {
        val p = IntArray(muestra.width * muestra.height)
        muestra.getPixels(p, 0, muestra.width, 0, 0, muestra.width, muestra.height)
        return tonoAutomaticoPixeles(p)
    }

    fun tonoAutomaticoPixeles(pixeles: IntArray): TonoGalaxy {
        if (pixeles.isEmpty()) return TonoGalaxy()
        val hist = IntArray(256); var sum = 0L
        for (c in pixeles) {
            val l = (54 * (c ushr 16 and 255) + 183 * (c ushr 8 and 255) + 19 * (c and 255)) shr 8
            hist[l]++; sum += l
        }
        fun percentile(q: Double): Int {
            val target = (pixeles.size * q).toInt(); var s = 0
            for (i in 0..255) { s += hist[i]; if (s > target) return i }
            return 255
        }
        val lo = percentile(.01); val hi = percentile(.99); val mean = sum.toDouble() / pixeles.size
        val brightness = ((128 - mean) * .55).roundToInt().coerceIn(-40, 40)
        val contrast = ((190.0 - (hi - lo)) * .22).roundToInt().coerceIn(-40, 40)
        val exposure = ((128 - mean) * .35).roundToInt().coerceIn(-40, 40)
        return TonoGalaxy().con(AjusteTono.BRILLO, brightness).con(AjusteTono.CONTRASTE, contrast).con(AjusteTono.EXPOSICION, exposure)
            .con(AjusteTono.REALCES, ((220 - hi) * .18).roundToInt().coerceIn(-40, 40))
            .con(AjusteTono.SOMBRAS, ((75 - lo) * .25).roundToInt().coerceIn(-40, 40))
    }

    internal fun cuboVideo(
        filtro: FiltroGalaxy,
        intensidad: Float,
        tono: TonoGalaxy,
        tamano: Int = 33,
    ): Array<Array<IntArray>> {
        val amount = intensidad.coerceIn(0f, 1f)
        val (pasosTono, _) = resolverTono(tono)
        val filtroCube = if (filtro == FiltroGalaxy.ORIGINAL || amount <= 0f) null else cube(slug(filtro.name))
        val scale = 255f / (tamano - 1)
        return Array(tamano) { r ->
            val rr = (r * scale).roundToInt()
            Array(tamano) { g ->
                val gg = (g * scale).roundToInt()
                IntArray(tamano) { b ->
                    val bb = (b * scale).roundToInt()
                    aplicarPasos(rgb(rr, gg, bb), pasosTono, filtroCube, amount)
                }
            }
        }
    }

    /**
     * Construye los efectos Media3 equivalentes para video.
     *
     * Cuando las LUTs cubren el filtro y los ajustes de tono activos, emite un único [SingleColorLut]
     * 3D de 33^3 con la composición tono → filtro y no usa [RgbMatrix]. Si falta alguna LUT,
     * mantiene [RgbMatrix] + [SingleColorLut] como respaldo para esos ajustes.
     *
     * El grano de película no aplica en video (sin ruido temporal en la LUT de color), y
     * nitidez/definición se omiten por ser filtros espaciales.
     */
    fun efectosVideo(filtro: FiltroGalaxy, intensidad: Float, tono: TonoGalaxy): List<Effect> {
        val amount = intensidad.coerceIn(0f, 1f)
        val hayColorTono = ajustesLut.any { tono[it] != 0 }
        val hayFiltro = filtro != FiltroGalaxy.ORIGINAL && amount > 0f
        if (!hayColorTono && !hayFiltro) return emptyList()

        val (pasosTono, tonoRespaldo) = resolverTono(tono)
        val filtroCube = if (!hayFiltro) null else cube(slug(filtro.name))
        val faltaFiltro = hayFiltro && filtroCube == null
        val faltaTono = ajustesLut.any { tonoRespaldo[it] != 0 }

        if (!faltaFiltro && !faltaTono) {
            return listOf(SingleColorLut.createFromCube(cuboVideo(filtro, amount, tono, 33)))
        }

        val filtroRespaldo = if (faltaFiltro) filtro else FiltroGalaxy.ORIGINAL
        val m = matriz(filtroRespaldo, amount, tonoRespaldo)
        val rgbMat = floatArrayOf(m[0], m[5], m[10], 0f, m[1], m[6], m[11], 0f, m[2], m[7], m[12], 0f, m[4] / 255f, m[9] / 255f, m[14] / 255f, 1f)
        val effects = mutableListOf<Effect>()
        effects += RgbMatrix { _, _ -> rgbMat }
        val n = 33
        val delta = deltas(filtroRespaldo, amount, tonoRespaldo)
        val scale = 255f / (n - 1)
        val cube = Array(n) { r ->
            Array(n) { g ->
                IntArray(n) { b ->
                    val base = aplicarPasos(
                        rgb((r * scale).roundToInt(), (g * scale).roundToInt(), (b * scale).roundToInt()),
                        pasosTono,
                        filtroCube,
                        amount,
                    )
                    val rr = (base ushr 16) and 255
                    val gg = (base ushr 8) and 255
                    val bb = base and 255
                    val y = (54 * rr + 183 * gg + 19 * bb) shr 8
                    rgb((rr + delta[0][y]).coerceIn(0, 255), (gg + delta[1][y]).coerceIn(0, 255), (bb + delta[2][y]).coerceIn(0, 255))
                }
            }
        }
        if (cube.indices.any { r ->
                cube[r].indices.any { g ->
                    cube[r][g].indices.any { b ->
                        cube[r][g][b] != Color.rgb((r * scale).roundToInt(), (g * scale).roundToInt(), (b * scale).roundToInt())
                    }
                }
            }
        ) {
            effects += SingleColorLut.createFromCube(cube)
        }
        return effects
    }

    private fun rgb(r: Int, g: Int, b: Int) = -0x1000000 or (r shl 16) or (g shl 8) or b

    fun cuboLutIdentidad(tamano: Int = 33): Array<Array<IntArray>> {
        require(tamano > 1)
        return Array(tamano) { r ->
            Array(tamano) { g ->
                IntArray(tamano) { b ->
                    val scale = 255f / (tamano - 1)
                    rgb((r * scale).roundToInt(), (g * scale).roundToInt(), (b * scale).roundToInt())
                }
            }
        }
    }

    fun colorPuntual(bmp: Bitmap, tonoHue: Float, tolerancia: Float): Bitmap {
        val out = bmp.copy(Bitmap.Config.ARGB_8888, true)
        val px = IntArray(out.width * out.height)
        out.getPixels(px, 0, out.width, 0, 0, out.width, out.height)
        colorPuntualPixeles(px, tonoHue, tolerancia)
        out.setPixels(px, 0, out.width, 0, 0, out.width, out.height)
        return out
    }

    fun colorPuntualPixeles(px: IntArray, tonoHue: Float, tolerancia: Float) {
        val tol = tolerancia.coerceAtLeast(1f)
        for (i in px.indices) {
            val c = px[i]
            val r = c ushr 16 and 255; val g = c ushr 8 and 255; val b = c and 255
            val rf = r / 255f; val gf = g / 255f; val bf = b / 255f
            val hi = max(rf, max(gf, bf)); val lo = min(rf, min(gf, bf)); val delta = hi - lo
            val hue = if (delta == 0f) 0f else when (hi) {
                rf -> 60f * (((gf - bf) / delta) % 6f)
                gf -> 60f * ((bf - rf) / delta + 2f)
                else -> 60f * ((rf - gf) / delta + 4f)
            }.let { (it + 360f) % 360f }
            val sat = if (hi == 0f) 0f else delta / hi
            var d = abs(hue - tonoHue % 360f); d = min(d, 360f - d)
            val keep = (1f - d / tol).coerceIn(0f, 1f)
            val y = .213f * r + .715f * g + .072f * b
            val s = sat * keep
            val nr = (y + (r - y) * s).roundToInt().coerceIn(0, 255)
            val ng = (y + (g - y) * s).roundToInt().coerceIn(0, 255)
            val nb = (y + (b - y) * s).roundToInt().coerceIn(0, 255)
            px[i] = (c and -0x1000000) or (nr shl 16) or (ng shl 8) or nb
        }
    }
}
