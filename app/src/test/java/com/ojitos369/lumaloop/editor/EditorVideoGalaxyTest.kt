package com.ojitos369.lumaloop.editor

import androidx.compose.ui.geometry.Offset
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.SingleColorLut
import com.ojitos369.lumaloop.editor.logica.AjusteTono
import com.ojitos369.lumaloop.editor.logica.ColorGalaxy
import com.ojitos369.lumaloop.editor.logica.FiltroGalaxy
import com.ojitos369.lumaloop.editor.logica.PilaHistorial
import com.ojitos369.lumaloop.editor.logica.RecorteNormalizado
import com.ojitos369.lumaloop.editor.logica.TonoGalaxy
import com.ojitos369.lumaloop.editor.CalculoEditorVideo as C
import com.ojitos369.lumaloop.editor.CodecVideo
import com.ojitos369.lumaloop.editor.EdicionVideo
import com.ojitos369.lumaloop.editor.EnderezadoVideo
import com.ojitos369.lumaloop.editor.HerramientaDibujo
import com.ojitos369.lumaloop.editor.PerspectivaVideo
import com.ojitos369.lumaloop.editor.StickerDeco
import com.ojitos369.lumaloop.editor.TiraVideo
import com.ojitos369.lumaloop.editor.TrazoDeco
import com.ojitos369.lumaloop.editor.VistaTira
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class EditorVideoGalaxyTest {
    private val eps = 1e-3

    // ---- Tira: tiempo <-> x con zoom y desplazamiento ----

    @Test fun sinZoomTodoElVideoCabe() {
        val v = VistaTira()
        assertEquals(0f, TiraVideo.msAX(0.0, v, 10_000, 1000f), 1e-3f)
        assertEquals(1000f, TiraVideo.msAX(10_000.0, v, 10_000, 1000f), 1e-3f)
        assertEquals(5000.0, TiraVideo.xAMs(500f, v, 10_000, 1000f), eps)
    }

    @Test fun conZoomYDesplazamientoSonInversos() {
        val v = VistaTira(zoom = 4f, inicioMs = 2500.0)
        // 10 s en 1000 px con zoom 4: 2.5 ms/px; se ven 2.5 s desde 2.5 s.
        assertEquals(2.5, TiraVideo.msPorPx(10_000, 1000f, 4f), eps)
        assertEquals(0f, TiraVideo.msAX(2500.0, v, 10_000, 1000f), 1e-3f)
        assertEquals(1000f, TiraVideo.msAX(5000.0, v, 10_000, 1000f), 1e-3f)
        for (x in listOf(0f, 123f, 999f)) assertEquals(x, TiraVideo.msAX(TiraVideo.xAMs(x, v, 10_000, 1000f), v, 10_000, 1000f), 1e-3f)
    }

    @Test fun pellizcoConservaElInstanteBajoElFoco() {
        val v0 = VistaTira()
        val foco = 300f
        val msFoco = TiraVideo.xAMs(foco, v0, 10_000, 1000f)
        val v1 = TiraVideo.zoomEnFoco(v0, 3f, foco, 10_000, 1000f)
        assertEquals(3f, v1.zoom, 1e-4f)
        assertEquals(msFoco, TiraVideo.xAMs(foco, v1, 10_000, 1000f), eps)
    }

    @Test fun zoomLimitadoDe1a20YVistaDentroDelVideo() {
        val v = TiraVideo.zoomEnFoco(VistaTira(), 100f, 1000f, 10_000, 1000f)
        assertEquals(20f, v.zoom, 1e-4f)
        // En el borde derecho la vista no pasa del final: inicio = 10 s - 0.5 s.
        assertEquals(9500.0, v.inicioMs, eps)
        val alejado = TiraVideo.zoomEnFoco(v, 0.001f, 500f, 10_000, 1000f)
        assertEquals(1f, alejado.zoom, 1e-4f)
        assertEquals(0.0, alejado.inicioMs, eps)
        assertEquals(VistaTira(1f, 0.0), TiraVideo.zoomEnFoco(VistaTira(), Float.NaN, 10f, 10_000, 1000f))
    }

    @Test fun desplazarConUnDedo() {
        val v = VistaTira(zoom = 4f, inicioMs = 2500.0)
        // Arrastrar 100 px a la izquierda avanza 250 ms.
        assertEquals(2750.0, TiraVideo.desplazar(v, -100f, 10_000, 1000f).inicioMs, eps)
        // No pasa del principio ni del final.
        assertEquals(0.0, TiraVideo.desplazar(v, 5000f, 10_000, 1000f).inicioMs, eps)
        assertEquals(7500.0, TiraVideo.desplazar(v, -50_000f, 10_000, 1000f).inicioMs, eps)
    }

    @Test fun seguirCabezalPasaDePagina() {
        val v = VistaTira(zoom = 4f, inicioMs = 0.0)
        assertEquals(v, TiraVideo.seguir(v, 1000, 10_000))
        val siguiente = TiraVideo.seguir(v, 3000, 10_000)
        assertEquals(3000.0 - 250.0, siguiente.inicioMs, eps)
    }

    // ---- Deshacer / rehacer ----

    @Test fun pilaDeshaceYRehaceEdiciones() {
        val base = EdicionVideo(10_000)
        val pila = PilaHistorial(base)
        assertFalse(pila.puedeDeshacer)
        val recortada = base.copy(inicioMs = 1000)
        assertTrue(pila.registrar(recortada))
        assertFalse(pila.registrar(recortada.copy())) // igual: no se duplica
        val volteada = C.volteada(recortada)
        pila.registrar(volteada)
        assertEquals(recortada, pila.deshacer())
        assertEquals(base, pila.deshacer())
        assertNull(pila.deshacer())
        assertEquals(recortada, pila.rehacer())
        // Registrar tras deshacer borra la rama de rehacer.
        pila.registrar(recortada.copy(volumen = 50))
        assertFalse(pila.puedeRehacer)
    }

    @Test fun revertirYCambios() {
        val e = EdicionVideo(10_000)
        assertFalse(e.conCambios)
        assertTrue(e.copy(volteado = true).conCambios)
        assertTrue(e.copy(enderezado = 3f).conCambios)
        assertTrue(e.copy(volumen = 40).conCambios)
        assertTrue(e.copy(ladoCortoSalida = 360).conCambios)
        assertTrue(e.copy(codec = CodecVideo.HEVC).conCambios)
        assertEquals(e, C.revertida(e.copy(volteado = true, inicioMs = 400, volumen = 10)))
    }

    @Test fun conCambiosYDeshacerDeColorDecoracionesYPerspectiva() {
        val base = EdicionVideo(10_000)
        assertFalse(base.conCambios)

        // Filtro e intensidad
        val conFiltro = C.conFiltro(base, FiltroGalaxy.PELICULA_AURA)
        assertTrue(conFiltro.conCambios)
        assertFalse(C.conIntensidadFiltro(conFiltro, 0f).conCambios)
        assertFalse(C.conFiltro(conFiltro, FiltroGalaxy.ORIGINAL).conCambios)

        // Tono
        val conTono = C.conTono(base, AjusteTono.BRILLO, 35)
        assertTrue(conTono.conCambios)
        assertEquals(35, conTono.tono[AjusteTono.BRILLO])
        assertFalse(C.conTono(conTono, AjusteTono.BRILLO, 0).conCambios)
        assertEquals(100, C.conTono(base, AjusteTono.CONTRASTE, 999).tono[AjusteTono.CONTRASTE])

        // Decoraciones
        val trazo = TrazoDeco(1L, HerramientaDibujo.PLUMA, 0xFFFFFFFF.toInt(), 0.015f, listOf(Offset(0.2f, 0.2f)))
        val sticker = StickerDeco(2L, "⭐", Offset(0.5f, 0.5f))
        val conDeco = C.conDecoraciones(base, listOf(trazo, sticker))
        assertTrue(conDeco.conCambios)
        assertFalse(C.conDecoraciones(conDeco, emptyList()).conCambios)

        // Perspectiva H y V (-100..100)
        val conPh = C.conPerspectivaH(base, 40f)
        val conPv = C.conPerspectivaV(conPh, -25f)
        assertTrue(conPh.conCambios)
        assertTrue(conPv.conCambios)
        assertEquals(100f, C.conPerspectivaH(base, 500f).perspectivaH, 1e-4f)
        assertEquals(-100f, C.conPerspectivaV(base, -500f).perspectivaV, 1e-4f)

        // Deshacer / rehacer recorriendo todos los nuevos campos
        val pila = PilaHistorial(base)
        pila.registrar(conFiltro)
        pila.registrar(conTono)
        pila.registrar(conDeco)
        pila.registrar(conPv)
        assertEquals(conDeco, pila.deshacer())
        assertEquals(conTono, pila.deshacer())
        assertEquals(conFiltro, pila.deshacer())
        assertEquals(base, pila.deshacer())
        assertNull(pila.deshacer())
        assertEquals(conFiltro, pila.rehacer())
        assertEquals(base, C.revertida(conPv))
    }

    @Test fun volteoReflejaRecorteYRotacionDeLaVista() {
        val e = EdicionVideo(1000, recorte = RecorteNormalizado(0.1f, 0.2f, 0.5f, 0.9f))
        val v = C.volteada(e)
        assertEquals(RecorteNormalizado(0.5f, 0.2f, 0.9f, 0.9f), v.recorte)
        // Con volteo, girar la vista a la derecha gira el cuadro a la izquierda.
        assertEquals(270, C.rotada(v).rotacion)
        assertEquals(90, C.rotada(e).rotacion)
        assertEquals(45f, C.conEnderezado(e, 80f).enderezado)
        assertEquals(0, C.conVolumen(e, -5).volumen)
    }

    // ---- Enderezado ----

    @Test fun escalaDelEnderezadoCubreElCuadro() {
        assertEquals(1f, EnderezadoVideo.escala(0f, 1920f, 1080f), 1e-6f)
        val g = 10f
        val r = Math.toRadians(g.toDouble())
        val k = EnderezadoVideo.escala(g, 1920f, 1080f)
        assertEquals((cos(r) + 1920.0 / 1080.0 * sin(r)).toFloat(), k, 1e-5f)
        assertEquals(k, EnderezadoVideo.escala(-g, 1920f, 1080f), 1e-6f)
        assertEquals(k, EnderezadoVideo.escala(g, 1080f, 1920f), 1e-6f)
        // Las esquinas del cuadro original quedan dentro del rotado y escalado (comprobación en píxeles).
        val w = 1920.0; val h = 1080.0
        for ((x, y) in listOf(w / 2 to h / 2, -w / 2 to h / 2)) {
            val xr = x * cos(r) + y * sin(r)
            val yr = -x * sin(r) + y * cos(r)
            assertTrue(kotlin.math.abs(xr) <= k * w / 2 + 1e-6)
            assertTrue(kotlin.math.abs(yr) <= k * h / 2 + 1e-6)
        }
    }

    @Test fun matrizNdcRotaEnSentidoHorarioYVoltea() {
        // Cuadrado, 90° horario: arriba (0, 1) pasa a la derecha (1, 0) — la escala de 90° en un cuadrado es 1.
        val m = EnderezadoVideo.matrizNdc(90f, false, 100f, 100f)
        val (x, y) = EnderezadoVideo.aplicar(m, 0f, 1f)
        assertEquals(1f, x, 1e-4f); assertEquals(0f, y, 1e-4f)
        // Solo volteo: x cambia de signo.
        val f = EnderezadoVideo.matrizNdc(0f, true, 1920f, 1080f)
        assertEquals(-0.5f to 0.25f, EnderezadoVideo.aplicar(f, 0.5f, 0.25f))
        // Rectángulo: rotar en píxeles conserva distancias (prueba de no deformación).
        val g = 20f
        val mr = EnderezadoVideo.matrizNdc(g, false, 200f, 100f)
        val k = EnderezadoVideo.escala(g, 200f, 100f)
        val (nx, ny) = EnderezadoVideo.aplicar(mr, 1f, 0f) // punto (100 px, 0)
        val dist = kotlin.math.hypot(nx * 100.0, ny * 50.0)
        assertEquals(100.0 * k, dist, 1e-3)
    }

    // ---- Tamaño y formato ----

    @Test fun resolucionesYDimensiones() {
        assertEquals(listOf(240), C.resolucionesMenores(640, 360))
        assertEquals(listOf(720, 480, 360), C.resolucionesMenores(1920, 1080))
        assertEquals(1280 to 720, C.dimensionesConLado(1920, 1080, 720))
        assertEquals(720 to 1280, C.dimensionesConLado(1080, 1920, 720))
        assertEquals(1920 to 1080, C.dimensionesConLado(1920, 1080, null))
        assertEquals("0:03", C.formatoCorto(2958))
        assertEquals("1:05", C.formatoCorto(65_000))
    }

    @Test fun efectosVideoUsaSingleColorLutSinRgbMatrix() {
        val efectos = ColorGalaxy.efectosVideo(
            FiltroGalaxy.ORIGINAL,
            1f,
            TonoGalaxy().con(AjusteTono.BRILLO, 50),
        )
        assertTrue(efectos.filterIsInstance<RgbMatrix>().isEmpty())
        assertEquals(1, efectos.filterIsInstance<SingleColorLut>().size)
        assertTrue(ColorGalaxy.efectosVideo(FiltroGalaxy.ORIGINAL, 1f, TonoGalaxy()).isEmpty())
    }

    // ---- Perspectiva H y V ----

    @Test fun matrizPerspectivaEsIdentidadEnCeroYMapeaEsquinasANdc() {
        val id = PerspectivaVideo.matrizNdc(0f, 0f)
        assertEquals(1f, id[0], 1e-5f); assertEquals(0f, id[1], 1e-5f); assertEquals(0f, id[2], 1e-5f)
        assertEquals(0f, id[3], 1e-5f); assertEquals(1f, id[4], 1e-5f); assertEquals(0f, id[5], 1e-5f)
        assertEquals(0f, id[6], 1e-5f); assertEquals(0f, id[7], 1e-5f); assertEquals(1f, id[8], 1e-5f)

        val destino = listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)
        for ((ph, pv) in listOf(100f to 0f, -80f to 0f, 0f to 100f, 0f to -65f, 75f to -45f, -100f to 100f)) {
            val m = PerspectivaVideo.matrizNdc(ph, pv)
            val src = PerspectivaVideo.esquinasNdc(ph, pv)
            for (i in 0 until 4) {
                val (nx, ny) = PerspectivaVideo.aplicar(m, src[i * 2], src[i * 2 + 1])
                assertEquals("ph=$ph pv=$pv esquina=$i x", destino[i].first, nx, 1e-4f)
                assertEquals("ph=$ph pv=$pv esquina=$i y", destino[i].second, ny, 1e-4f)
            }
            // Las 4 esquinas de entrada tienen w > 0 (sin inversión proyectiva).
            for ((cx, cy) in destino) {
                val w = m[6] * cx + m[7] * cy + m[8]
                assertTrue("w positivo en ($cx,$cy) para ($ph,$pv): w=$w", w > 0.2f)
            }
        }
    }

    @Test fun matrizGlPerspectivaEsColumnMajorDeLaHomografia() {
        val m = PerspectivaVideo.matrizNdc(60f, -40f)
        val gl = PerspectivaVideo.matrizGl(60f, -40f)
        assertEquals(16, gl.size)
        // Multiplicar gl (column-major) por (x, y, 0, 1) coincide con matrizNdc (row-major).
        for ((x, y) in listOf(-0.5f to 0.3f, 0.8f to -0.6f, 0f to 0f)) {
            val gx = gl[0] * x + gl[4] * y + gl[12]
            val gy = gl[1] * x + gl[5] * y + gl[13]
            val gw = gl[3] * x + gl[7] * y + gl[15]
            val (mx, my) = PerspectivaVideo.aplicar(m, x, y)
            assertEquals(mx, gx / gw, 1e-5f)
            assertEquals(my, gy / gw, 1e-5f)
        }
    }

    @Test fun vistaPreviaPerspectivaMantieneSignoYCompensacion() {
        val neutra = PerspectivaVideo.vistaPrevia(0f, 0f, 1080f, 1920f, 3f)
        assertEquals(0f, neutra.rotationX, 1e-5f)
        assertEquals(0f, neutra.rotationY, 1e-5f)
        assertEquals(1f, neutra.scaleX, 1e-5f)
        assertEquals(1f, neutra.scaleY, 1e-5f)

        val posH = PerspectivaVideo.vistaPrevia(80f, 0f, 1080f, 1920f, 3f)
        assertTrue(posH.rotationY < 0f)
        assertTrue(posH.scaleX > 1f && posH.scaleY > 1f)

        val posV = PerspectivaVideo.vistaPrevia(0f, 80f, 1080f, 1920f, 3f)
        assertTrue(posV.rotationX > 0f)
        assertTrue(posV.scaleX > 1f && posV.scaleY > 1f)
    }
}
