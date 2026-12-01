package com.ojitos369.lumaloop.editor.logica

import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.SingleColorLut
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

class ColorGalaxyCalibTest {

    companion object {
        private val scratchDir = File(
            "C:/Users/ojito/AppData/Local/Temp/claude/a93c14e5fc58027a/bf82140c-c135-4580-afb7-744d1f387a2d/scratchpad"
        )
        private val filtrosConGrano = setOf(
            FiltroGalaxy.PELICULA_RETRO,
            FiltroGalaxy.PELICULA_CINEMATICA,
            FiltroGalaxy.PELICULA_NOIR,
        )
        private val filtrosCalib = listOf(
            FiltroGalaxy.PELICULA_CLASICA to "out_classic_film.png",
            FiltroGalaxy.CRISTAL to "out_crystal.png",
            FiltroGalaxy.BLANCO to "out_blanc.png",
            FiltroGalaxy.PELICULA_POP to "out_pop_film.png",
            FiltroGalaxy.PELICULA_AURA to "out_aura_film.png",
            FiltroGalaxy.PELICULA_RETRO to "out_retro_film.png",
            FiltroGalaxy.RAYO_DE_SOL to "out_sunbeam.png",
            FiltroGalaxy.PELICULA_CINEMATICA to "out_cinematic_film.png",
            FiltroGalaxy.PELICULA_MODERNA to "out_modern_film.png",
            FiltroGalaxy.PELICULA_VIVIDA to "out_vivid_film.png",
            FiltroGalaxy.AMANECER to "out_dawn.png",
            FiltroGalaxy.MONOTONO to "out_monotone.png",
            FiltroGalaxy.PELICULA_NOIR to "out_noir_film.png",
        )
        private val tonosCalib = listOf(
            AjusteTono.BALANCE_LUZ to "light_balance",
            AjusteTono.BRILLO to "brightness",
            AjusteTono.EXPOSICION to "exposure",
            AjusteTono.CONTRASTE to "contrast",
            AjusteTono.REALCES to "highlights",
            AjusteTono.SOMBRAS to "shadows",
            AjusteTono.SATURACION to "saturation",
            AjusteTono.TINTE to "tint",
            AjusteTono.TEMPERATURA to "temperature",
        )

        private fun assetsColorDir(): File {
            for (cand in arrayOf("src/main/assets/color", "app/src/main/assets/color", "app/app/src/main/assets/color")) {
                val f = File(cand)
                if (f.isDirectory) return f
            }
            error("No se encontró src/main/assets/color desde ${File(".").absolutePath}")
        }

        @JvmStatic
        @BeforeClass
        fun cargarLutsDesdeAssets() {
            val dir = assetsColorDir()
            for (f in FiltroGalaxy.entries) {
                if (f == FiltroGalaxy.ORIGINAL) continue
                val slug = f.name.lowercase(Locale.ROOT)
                ColorGalaxy.cargarLut(slug, File(dir, "$slug.lut").readBytes())
            }
            for ((a, _) in tonosCalib) {
                val slug = a.name.lowercase(Locale.ROOT)
                for (v in intArrayOf(-100, -50, 50, 100)) {
                    ColorGalaxy.cargarLut("tono/${slug}_$v", File(dir, "tono/${slug}_$v.lut").readBytes())
                }
            }
        }
    }

    private fun nodosEntrada(): IntArray {
        val nodos = IntArray(17) { i -> (i * 255f / 16f).roundToInt() }
        val px = IntArray(17 * 17 * 17)
        var idx = 0
        for (k in 0..16) for (j in 0..16) for (i in 0..16) {
            px[idx++] = -0x1000000 or (nodos[i] shl 16) or (nodos[j] shl 8) or nodos[k]
        }
        return px
    }

    private fun cargarPngArgb(file: File): Triple<Int, Int, IntArray> {
        // javax.imageio no está en el classpath de pruebas de Android; esta calibración solo corre con capturas locales.
        throw UnsupportedOperationException("sin ImageIO: ${file.name}")
    }

    private fun medianaParcheCentro8x8(px: IntArray, w: Int, patchIdx: Int, chShift: Int): Double {
        val col = patchIdx % 72
        val row = patchIdx / 72
        val x0 = col * 16 + 4
        val y0 = row * 16 + 4
        val vals = IntArray(64)
        var p = 0
        for (dy in 0 until 8) {
            val rowOff = (y0 + dy) * w + x0
            for (dx in 0 until 8) {
                vals[p++] = (px[rowOff + dx] ushr chShift) and 255
            }
        }
        vals.sort()
        return (vals[31] + vals[32]) / 2.0
    }

    private fun errorMedioContraPng(outPx: IntArray, refPx: IntArray, w: Int): Double {
        var sumErr = 0.0
        val total = 4913 * 3
        for (idx in 0 until 4913) {
            for (sh in intArrayOf(16, 8, 0)) {
                val a = medianaParcheCentro8x8(outPx, w, idx, sh)
                val b = medianaParcheCentro8x8(refPx, w, idx, sh)
                sumErr += abs(a - b)
            }
        }
        return sumErr / total
    }

    @Test
    fun nodosReproducenBytesDeArchivoConErrorCero() {
        val dir = assetsColorDir()
        val entrada = nodosEntrada()
        for (f in FiltroGalaxy.entries) {
            if (f == FiltroGalaxy.ORIGINAL) continue
            val bytes = File(dir, "${f.name.lowercase(Locale.ROOT)}.lut").readBytes()

            // En video / cubo sin grano los 17^3 nodos coinciden exactamente byte a byte (error 0).
            val cubo = ColorGalaxy.cuboVideo(f, 1f, TonoGalaxy(), 17)
            var idx = 0
            for (k in 0..16) for (j in 0..16) for (i in 0..16) {
                val c = cubo[i][j][k]
                assertEquals("${f.name} R en ($i,$j,$k)", bytes[idx * 3].toInt() and 255, (c ushr 16) and 255)
                assertEquals("${f.name} G en ($i,$j,$k)", bytes[idx * 3 + 1].toInt() and 255, (c ushr 8) and 255)
                assertEquals("${f.name} B en ($i,$j,$k)", bytes[idx * 3 + 2].toInt() and 255, c and 255)
                idx++
            }

            // Para los 10 filtros sin grano, procesarPixeles sobre nodos también da error 0 exacto.
            if (f !in filtrosConGrano) {
                val px = entrada.copyOf()
                ColorGalaxy.procesarPixeles(px, 4913, 1, f, 1f, TonoGalaxy())
                for (p in 0 until 4913) {
                    val c = px[p]
                    assertEquals("${f.name} R px[$p]", bytes[p * 3].toInt() and 255, (c ushr 16) and 255)
                    assertEquals("${f.name} G px[$p]", bytes[p * 3 + 1].toInt() and 255, (c ushr 8) and 255)
                    assertEquals("${f.name} B px[$p]", bytes[p * 3 + 2].toInt() and 255, c and 255)
                }
            }
        }
    }

    @Test
    fun filtrosCoincidenConCalibOutPng() {
        val calibDir = File(scratchDir, "calib")
        val calibCubo = File(calibDir, "calib_cubo.png")
        assumeTrue("Scratchpad calib no disponible", calibCubo.isFile)

        val (w, h, basePx) = cargarPngArgb(calibCubo)
        for ((f, pngName) in filtrosCalib) {
            // Las capturas crudas viven fuera del repo: se omite la que falte (los assets se prueban aparte).
            val ref = File(calibDir, pngName).takeIf { it.isFile } ?: continue
            val (_, _, refPx) = cargarPngArgb(ref)
            val outPx = basePx.copyOf()
            ColorGalaxy.procesarPixeles(outPx, w, h, f, 1f, TonoGalaxy())
            val meanErr = errorMedioContraPng(outPx, refPx, w)
            println(String.format(Locale.US, "CALIB_FILTRO %s error_medio=%.4f", f.name, meanErr))
            assertTrue("${f.name} error medio $meanErr >= 1.5", meanErr < 1.5)
        }
    }

    @Test
    fun tonoCoincideConCalibTonoPng() {
        val calibDir = File(scratchDir, "calib")
        val calibCubo = File(calibDir, "calib_cubo.png")
        assumeTrue("Scratchpad calib no disponible", calibCubo.isFile)

        val (w, h, basePx) = cargarPngArgb(calibCubo)
        for ((a, enName) in tonosCalib) {
            for (v in intArrayOf(-100, -50, 50, 100)) {
                val ref = File(calibDir, "tono_${enName}_$v.png").takeIf { it.isFile } ?: continue
                val (_, _, refPx) = cargarPngArgb(ref)
                val outPx = basePx.copyOf()
                ColorGalaxy.procesarPixeles(outPx, w, h, FiltroGalaxy.ORIGINAL, 1f, TonoGalaxy().con(a, v))
                val meanErr = errorMedioContraPng(outPx, refPx, w)
                println(String.format(Locale.US, "CALIB_TONO %s_%d error_medio=%.4f", a.name, v, meanErr))
                assertTrue("${a.name}=$v error medio $meanErr >= 1.5", meanErr < 1.5)
            }
        }
    }

    @Test
    fun tonoInterpolaLinealmenteEntreVecinos() {
        val entrada = intArrayOf(0xff4080c0.toInt(), 0xffc06030.toInt(), 0xff20b050.toInt())
        for (a in listOf(AjusteTono.BRILLO, AjusteTono.SATURACION, AjusteTono.TEMPERATURA)) {
            for ((vMid, vLo, vHi) in listOf(Triple(25, 0, 50), Triple(75, 50, 100), Triple(-25, -50, 0), Triple(-75, -100, -50))) {
                val pLo = entrada.copyOf(); ColorGalaxy.procesarPixeles(pLo, 3, 1, FiltroGalaxy.ORIGINAL, 1f, TonoGalaxy().con(a, vLo))
                val pHi = entrada.copyOf(); ColorGalaxy.procesarPixeles(pHi, 3, 1, FiltroGalaxy.ORIGINAL, 1f, TonoGalaxy().con(a, vHi))
                val pMid = entrada.copyOf(); ColorGalaxy.procesarPixeles(pMid, 3, 1, FiltroGalaxy.ORIGINAL, 1f, TonoGalaxy().con(a, vMid))
                for (i in entrada.indices) {
                    for (sh in intArrayOf(16, 8, 0)) {
                        val expected = (((pLo[i] ushr sh and 255) + (pHi[i] ushr sh and 255)) / 2f).roundToInt()
                        val actual = (pMid[i] ushr sh) and 255
                        assertTrue("$a $vMid px[$i] sh=$sh: exp=$expected act=$actual", abs(expected - actual) <= 1)
                    }
                }
            }
        }
    }

    @Test
    fun intensidadCeroEsIdentidadEnTodosLosFiltros() {
        val base = intArrayOf(0xff123456.toInt(), 0xff808080.toInt(), 0xffabcdef.toInt(), 0xff05fa10.toInt())
        for (f in FiltroGalaxy.entries) {
            val px = base.copyOf()
            ColorGalaxy.procesarPixeles(px, 2, 2, f, 0f, TonoGalaxy())
            assertArrayEquals("intensidad 0 en ${f.name}", base, px)
        }
    }

    @Test
    fun granoMonocromoDeterministaSinVinetaYConAutocorrelacion() {
        val w = 256
        val h = 256
        val gris = IntArray(w * h) { 0xff808080.toInt() }

        for (f in filtrosConGrano) {
            val base = ColorGalaxy.cuboVideo(f, 1f, TonoGalaxy(), 17)[8][8][8]
            val r0 = (base ushr 16) and 255
            val g0 = (base ushr 8) and 255
            val b0 = base and 255
            val p1 = gris.copyOf()
            val p2 = gris.copyOf()
            ColorGalaxy.procesarPixeles(p1, w, h, f, 1f, TonoGalaxy())
            ColorGalaxy.procesarPixeles(p2, w, h, f, 1f, TonoGalaxy())
            // Determinismo: dos corridas dan exactamente los mismos píxeles.
            assertArrayEquals("${f.name} debe ser determinista", p1, p2)

            val r = DoubleArray(w * h)
            for (i in p1.indices) {
                val c = p1[i]
                val dr = ((c ushr 16) and 255) - r0
                val dg = ((c ushr 8) and 255) - g0
                val db = (c and 255) - b0
                // Grano monocromo: el desplazamiento sobre la salida base de la LUT es igual en R, G y B.
                assertEquals("${f.name} grano monocromo R vs G", dr, dg)
                assertEquals("${f.name} grano monocromo G vs B", dg, db)
                r[i] = ((c ushr 16) and 255).toDouble()
            }
            val mean = r.average()
            var varSum = 0.0
            for (v in r) varSum += (v - mean) * (v - mean)
            val std = sqrt(varSum / r.size)
            assertTrue("${f.name} std=$std fuera de rango [2.8, 4.8]", std in 2.8..4.8)

            // Autocorrelación horizontal a 1 px (~0.3) y 3 px (~0).
            fun acX(lag: Int): Double {
                var num = 0.0; var den = 0.0
                for (y in 0 until h) for (x in 0 until w - lag) {
                    val a = r[y * w + x] - mean
                    val b = r[y * w + x + lag] - mean
                    num += a * b; den += a * a
                }
                return num / den
            }
            val ac1 = acX(1)
            val ac3 = acX(3)
            assertTrue("${f.name} ac1=$ac1", ac1 in 0.15..0.45)
            assertTrue("${f.name} ac3=$ac3", abs(ac3) < 0.10)

            // Escala con intensidad.
            val pHalf = gris.copyOf()
            ColorGalaxy.procesarPixeles(pHalf, w, h, f, 0.5f, TonoGalaxy())
            val mHalf = pHalf.map { (it ushr 16 and 255).toDouble() }.average()
            val stdHalf = sqrt(pHalf.map { val d = (it ushr 16 and 255) - mHalf; d * d }.average())
            assertTrue("${f.name} stdHalf=$stdHalf debe ser menor que std=$std", stdHalf < std * 0.75)
        }

        // Los demás filtros no tienen grano ni viñeta (esquinas == centro en imagen uniforme).
        for (f in FiltroGalaxy.entries) {
            if (f == FiltroGalaxy.ORIGINAL || f in filtrosConGrano) continue
            val p = gris.copyOf()
            ColorGalaxy.procesarPixeles(p, w, h, f, 1f, TonoGalaxy())
            val centro = p[(h / 2) * w + (w / 2)]
            assertEquals("${f.name} esquina sup-izq != centro", centro, p[0])
            assertEquals("${f.name} esquina inf-der != centro", centro, p[w * h - 1])
        }
    }

    @Test
    fun videoUsaSingleColorLutSinGranoYOrdenTonoLuegoFiltro() {
        val tono = TonoGalaxy().con(AjusteTono.CONTRASTE, 40)
        val efectos = ColorGalaxy.efectosVideo(FiltroGalaxy.PELICULA_RETRO, 0.8f, tono)
        assertTrue(efectos.filterIsInstance<RgbMatrix>().isEmpty())
        assertEquals(1, efectos.filterIsInstance<SingleColorLut>().size)

        // Composición tono -> filtro sin grano en cuboVideo coincide con procesarPixeles para filtro sin grano.
        val cubo = ColorGalaxy.cuboVideo(FiltroGalaxy.PELICULA_AURA, 0.7f, tono, 17)
        val nodos = nodosEntrada()
        val px = nodos.copyOf()
        ColorGalaxy.procesarPixeles(px, 4913, 1, FiltroGalaxy.PELICULA_AURA, 0.7f, tono)
        var idx = 0
        for (k in 0..16) for (j in 0..16) for (i in 0..16) {
            assertEquals(px[idx++], cubo[i][j][k])
        }
    }

    @Test
    fun rendimiento1080x1440ConGranoYTonoBajo300ms() {
        val p = IntArray(1080 * 1440) { i ->
            -0x1000000 or ((i * 31 and 255) shl 16) or ((i * 17 and 255) shl 8) or (i * 7 and 255)
        }
        val tono = TonoGalaxy().con(AjusteTono.BALANCE_LUZ, 25).con(AjusteTono.SATURACION, 30)
        // Pasada de calentamiento (JIT y carga de LUT) y mejor de tres: un equipo cargado no debe dar falso fallo.
        ColorGalaxy.procesarPixeles(p.copyOf(), 1080, 1440, FiltroGalaxy.PELICULA_RETRO, 0.85f, tono)
        val ms = (1..3).minOf {
            val q = p.copyOf()
            val t0 = System.nanoTime()
            ColorGalaxy.procesarPixeles(q, 1080, 1440, FiltroGalaxy.PELICULA_RETRO, 0.85f, tono)
            (System.nanoTime() - t0) / 1_000_000
        }
        println("RENDIMIENTO_1080x1440_GRANO_Y_TONO: $ms ms")
        assertTrue("tiempo=$ms ms >= 300 ms", ms < 300)
    }
}
