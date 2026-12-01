package com.ojitos369.lumaloop.editor

import com.ojitos369.lumaloop.editor.CalculoEditorVideo as C
import com.ojitos369.lumaloop.editor.EdicionVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.ojitos369.lumaloop.editor.logica.AsideroRecorte
import com.ojitos369.lumaloop.editor.logica.ProporcionRecorte
import com.ojitos369.lumaloop.editor.logica.RecorteNormalizado
import com.ojitos369.lumaloop.editor.RecorteVideo as R

class EditorVideoLogicaTest {
    private val eps = 1e-6

    @Test fun fpsRespaldoCuandoNoHayTasaValida() {
        assertEquals(30f, C.fpsValido(null))
        assertEquals(30f, C.fpsValido(0f))
        assertEquals(30f, C.fpsValido(Float.NaN))
        assertEquals(30f, C.fpsValido(10_000f))
        assertEquals(60f, C.fpsValido(60f))
        assertEquals(1000.0 / 30, C.msPorFotograma(0f), eps)
    }

    @Test fun limitesDeZoom() {
        // Todo el video (10 s) cabe en 1000 px: 10 ms/px.
        assertEquals(10.0, C.msPorPxMaximo(10_000, 1000f), eps)
        // Un fotograma a 30 fps ocupa 150 px: 33.33/150 ms/px.
        assertEquals(1000.0 / 30 / 150, C.msPorPxMinimo(30f, 150f), eps)
        assertEquals(10.0, C.limitarZoom(50.0, 0.2, 10.0), eps)
        assertEquals(0.2, C.limitarZoom(0.01, 0.2, 10.0), eps)
        // Video más corto que un fotograma en pantalla: manda el mínimo, sin excepción.
        assertEquals(0.5, C.limitarZoom(0.1, 0.5, 0.3), eps)
    }

    @Test fun pellizcoAcercaYAleja() {
        assertEquals(5.0, C.aplicarZoom(10.0, 2f, 0.1, 10.0), eps)
        assertEquals(10.0, C.aplicarZoom(10.0, 0.5f, 0.1, 10.0), eps) // ya en el máximo
        assertEquals(0.1, C.aplicarZoom(0.15, 4f, 0.1, 10.0), eps)
        assertEquals(10.0, C.aplicarZoom(10.0, 0f, 0.1, 10.0), eps) // factor inválido no cambia
    }

    @Test fun msYPxSonInversos() {
        val px = C.msAPx(1500.0, 1000, 2.0, 500f)
        assertEquals(750f, px, 1e-3f)
        assertEquals(1500.0, C.pxAMs(px, 1000, 2.0, 500f), 1e-3)
        assertEquals(1000.0, C.pxAMs(500f, 1000, 2.0, 500f), eps) // el centro es el cabezal
    }

    @Test fun arrastrarMueveElCabezalEnSentidoContrario() {
        assertEquals(800L, C.arrastrar(1000, 100f, 2.0, 5000))
        assertEquals(1200L, C.arrastrar(1000, -100f, 2.0, 5000))
        assertEquals(0L, C.arrastrar(100, 1000f, 2.0, 5000))
        assertEquals(5000L, C.arrastrar(4900, -1000f, 2.0, 5000))
    }

    @Test fun ajusteAlFotogramaMasCercano() {
        // 30 fps: fotogramas en 0, 33, 66, 100...
        assertEquals(33L, C.ajustarAFotograma(40, 30f, 10_000))
        assertEquals(66L, C.ajustarAFotograma(60, 30f, 10_000))
        assertEquals(0L, C.ajustarAFotograma(10, 30f, 10_000))
        // Ida y vuelta estable: el instante de un fotograma vuelve a su índice.
        for (i in 0L..300L) assertEquals(i, C.indiceFotograma(C.tiempoFotograma(i, 29.97f), 29.97f))
        assertEquals(1000L, C.ajustarAFotograma(5000, 30f, 1000))
    }

    @Test fun pasoDeFotograma() {
        assertEquals(33L, C.pasoFotograma(0, 30f, 10_000, 1))
        assertEquals(66L, C.pasoFotograma(33, 30f, 10_000, 1))
        assertEquals(33L, C.pasoFotograma(66, 30f, 10_000, -1))
        assertEquals(0L, C.pasoFotograma(0, 30f, 10_000, -1))
        assertEquals(16L, C.pasoFotograma(0, 60f, 10_000, 1))
        assertEquals(100L, C.pasoFotograma(99, 30f, 100, 1)) // no pasa del final
    }

    @Test fun recorteMinimoDeUnFotograma() {
        val e = EdicionVideo(10_000)
        assertEquals(34L, C.recorteMinimoMs(30f))
        val a = C.conInicio(e.copy(finMs = 1000), 990, 30f)
        assertEquals(966L, a.inicioMs)
        val b = C.conFin(e.copy(inicioMs = 1000), 1010, 30f)
        assertEquals(1034L, b.finMs)
        assertEquals(0L, C.conInicio(e, -50, 30f).inicioMs)
        assertEquals(10_000L, C.conFin(e, 20_000, 30f).finMs)
        // Video más corto que un fotograma: no truena.
        val corto = EdicionVideo(10)
        assertEquals(0L, C.conInicio(corto, 5, 30f).inicioMs)
        assertEquals(10L, C.conFin(corto, 0, 30f).finMs)
    }

    @Test fun cambiosYDuracionDeSalida() {
        val e = EdicionVideo(10_000)
        assertFalse(e.conCambios)
        assertTrue(C.conVelocidad(e, 2f).conCambios)
        assertTrue(e.copy(silenciar = true).conCambios)
        assertTrue(C.rotada(e).conCambios)
        assertFalse(C.rotada(C.rotada(C.rotada(C.rotada(e)))).conCambios)
        assertEquals(5_000L, C.conVelocidad(e, 2f).duracionSalidaMs)
        assertEquals(8_000L, e.copy(inicioMs = 1000, finMs = 3000, velocidad = 0.25f).duracionSalidaMs)
        assertEquals(0.25f, C.conVelocidad(e, 0.1f).velocidad)
        assertEquals(2f, C.conVelocidad(e, 9f).velocidad)
        assertEquals(1f, C.conVelocidad(e, Float.NaN).velocidad)
    }

    @Test fun rotacionYGrados() {
        assertEquals(90, C.rotada(EdicionVideo(1)).rotacion)
        assertEquals(0, C.rotada(EdicionVideo(1, rotacion = 270)).rotacion)
        assertEquals(270f, C.gradosAntihorario(90))
        assertEquals(0f, C.gradosAntihorario(0))
        assertEquals(180f, C.gradosAntihorario(180))
    }

    @Test fun duracionRealDelReproductor() {
        val e = EdicionVideo(10_000)
        assertEquals(EdicionVideo(12_000), C.conDuracion(e, 12_000, 30f))
        val r = C.conDuracion(e.copy(inicioMs = 9_000, finMs = 9_500), 5_000, 30f)
        assertEquals(5_000L, r.finMs)
        assertEquals(4_966L, r.inicioMs)
        assertEquals(e, C.conDuracion(e, 0, 30f))
    }

    @Test fun duracionDeMiniaturaPorNiveles() {
        // 30 fps y 1 ms/px: un fotograma mide 33 px; para 40 px hace falta el doble.
        assertEquals(2000.0 / 30, C.duracionMiniatura(1.0, 40f, 30f), eps)
        // Zoom máximo (un fotograma ≈ 150 px): una miniatura por fotograma.
        assertEquals(1000.0 / 30, C.duracionMiniatura(1000.0 / 30 / 150, 40f, 30f), eps)
        // Niveles discretos: zooms parecidos comparten duración (y caché).
        assertEquals(C.duracionMiniatura(10.0, 40f, 30f), C.duracionMiniatura(9.0, 40f, 30f), eps)
    }

    @Test fun miniaturasVisiblesConMargenYLimites() {
        // Cabezal en 0 al centro (500 px) con 1 ms/px y miniaturas de 100 ms: se ven 0..500 ms.
        val v = C.miniaturasVisibles(0, 1.0, 1000f, 500f, 100.0, 10_000)
        assertEquals(0L, v.first())
        assertEquals(600L, v.last()) // 500 ms visibles + 1 de margen
        // Al final del video no pasa de la última miniatura.
        val f = C.miniaturasVisibles(10_000, 1.0, 1000f, 500f, 100.0, 10_000)
        assertEquals(9_900L, f.last())
        assertEquals(9_400L, f.first())
        assertTrue(C.miniaturasVisibles(0, 1.0, 0f, 0f, 100.0, 10_000).isEmpty())
        // Con más zoom aparecen más miniaturas por segundo de video.
        val lejos = C.duracionMiniatura(10.0, 40f, 30f)
        val cerca = C.duracionMiniatura(0.5, 40f, 30f)
        assertTrue(cerca < lejos)
    }

    @Test fun textosYDestino() {
        assertEquals("0:00.000", C.formatoTiempo(0))
        assertEquals("1:05.033", C.formatoTiempo(65_033))
        assertEquals("1:00:00.001", C.formatoTiempo(3_600_001))
        assertEquals("0:00.000", C.formatoTiempo(-5))
        assertEquals("viaje_editado.mp4", C.nombreEditado("viaje.mov"))
        assertEquals("a.b_editado.mp4", C.nombreEditado("a.b.mp4"))
        assertEquals("video_editado.mp4", C.nombreEditado(".mp4"))
        assertEquals("DCIM/Camera/", C.carpetaVideoJunto("DCIM/Camera/"))
        assertEquals("Movies/", C.carpetaVideoJunto("Download/"))
    }

    @Test fun escalaAlRotar() {
        assertEquals(1f, C.escalaRotada(1000f, 500f, 1920f, 1080f, 0), 1e-4f)
        // Caja 1000x500, video 16:9 ajustado a 888.9x500; girado ocupa 500x888.9 → escala 500/888.9.
        assertEquals(0.5625f, C.escalaRotada(1000f, 500f, 1920f, 1080f, 90), 1e-4f)
        // Video vertical en caja horizontal: girado llena más.
        assertEquals(1.0f, C.escalaRotada(1000f, 1000f, 1000f, 1000f, 270), 1e-4f)
    }

    @Test fun recorteDeAudioRespetaDuracionFinalYDuracionDisponible() {
        assertEquals(0L to 12_500L, C.recorteAudio(12_500L, 30_000L))
        assertEquals(0L to 8_000L, C.recorteAudio(12_500L, 8_000L))
        assertEquals(0L to 0L, C.recorteAudio(12_500L, 0L))
    }

    // ---- Recorte espacial ----

    @Test fun recorte16a9HorizontalSobreVertical() {
        val e = R.conProporcion(EdicionVideo(1000), ProporcionRecorte.R_16_9, false, 2f, 1080, 1920)
        assertEquals(0f, e.recorte.izq, 1e-5f); assertEquals(1f, e.recorte.der, 1e-5f)
        assertEquals(0.5f, (e.recorte.arr + e.recorte.aba) / 2f, 1e-5f)
        assertEquals(1080 to 608, R.dimensionesSalida(e, 1080, 1920))
        assertTrue(e.conCambios)
    }

    @Test fun recorte9a16SobreHorizontal() {
        val e = R.conProporcion(EdicionVideo(1000), ProporcionRecorte.R_16_9, true, 2f, 1920, 1080)
        assertEquals(0f, e.recorte.arr, 1e-5f); assertEquals(1f, e.recorte.aba, 1e-5f)
        assertEquals(608 to 1080, R.dimensionesSalida(e, 1920, 1080))
    }

    @Test fun recorteWallpaperUsaRatioDePantalla() {
        // Pantalla 20:9 en vertical sobre 1920x1080: 1080 * 9 / 20 = 486.
        val e = R.conProporcion(EdicionVideo(1000), ProporcionRecorte.WALLPAPER, true, 20f / 9f, 1920, 1080)
        assertEquals(486 to 1080, R.dimensionesSalida(e, 1920, 1080))
        val h = R.conProporcion(EdicionVideo(1000), ProporcionRecorte.WALLPAPER, false, 20f / 9f, 1080, 1920)
        assertEquals(1080 to 486, R.dimensionesSalida(h, 1080, 1920))
    }

    @Test fun recorteLibreEsCuadroCompleto() {
        val e = R.conProporcion(EdicionVideo(1000), ProporcionRecorte.LIBRE, false, 2f, 1920, 1080)
        assertTrue(e.recorte.esCompleto)
        assertFalse(e.conCambios)
        assertEquals(1920 to 1080, R.dimensionesSalida(e, 1920, 1080))
    }

    @Test fun recorte1a1De1080pDa1080x1080YNdc() {
        val e = R.conProporcion(EdicionVideo(1000), ProporcionRecorte.R_1_1, false, 2f, 1920, 1080)
        assertEquals(1080 to 1080, R.dimensionesSalida(e, 1920, 1080))
        val p = R.pixeles(e.recorte, 1920, 1080)
        assertEquals(420, p.izq); assertEquals(1500, p.der)
        val n = R.ndc(p, 1920, 1080) // izq, der, abajo, arriba
        assertEquals(-1f + 2f * 420 / 1920, n[0], 1e-5f)
        assertEquals(-1f + 2f * 1500 / 1920, n[1], 1e-5f)
        assertEquals(-1f, n[2], 1e-5f)
        assertEquals(1f, n[3], 1e-5f)
    }

    @Test fun recorteConRotacionUsaCuadroRotado() {
        // 1920x1080 girado 90°: el cuadro es 1080x1920 y 16:9 horizontal da 1080x608.
        val e = R.conProporcion(EdicionVideo(1000, rotacion = 90), ProporcionRecorte.R_16_9, false, 2f, 1920, 1080)
        assertEquals(1080 to 608, R.dimensionesSalida(e, 1920, 1080))
        // Rotar con la edición gira el recorte y cambia la orientación de la proporción.
        val r = C.rotada(e)
        assertTrue(r.vertical)
        assertEquals(608 to 1080, R.dimensionesSalida(r, 1920, 1080))
    }

    @Test fun ladosImparesSeVuelvenPares() {
        val p = R.pixeles(RecorteNormalizado(0f, 0f, 0.5f, 0.5f), 1001, 999)
        assertEquals(0, p.ancho % 2); assertEquals(0, p.alto % 2)
    }

    @Test fun moverNoSaleDelCuadro() {
        val r = R.mover(RecorteNormalizado(0.2f, 0.2f, 0.6f, 0.6f), 0.9f, -0.9f)
        assertEquals(0.6f, r.izq, 1e-5f); assertEquals(1f, r.der, 1e-5f)
        assertEquals(0f, r.arr, 1e-5f); assertEquals(0.4f, r.aba, 1e-5f)
    }

    @Test fun esquinaConRatioFijoLoConserva() {
        val ratioN = R.ratioNormalizado(1f, 1920, 1080)!! // 1:1 en píxeles
        val inicial = R.centrado(1f, 1920, 1080)
        val r = R.redimensionar(inicial, AsideroRecorte.INF_DER, -0.1f, -0.05f, ratioN)
        assertEquals(1f, r.ancho * 1920 / (r.alto * 1080), 1e-3f)
        assertEquals(inicial.izq, r.izq, 1e-5f); assertEquals(inicial.arr, r.arr, 1e-5f)
        assertTrue(r.ancho < inicial.ancho)
        // Crecer no pasa del cuadro.
        val g = R.redimensionar(r, AsideroRecorte.INF_DER, 5f, 5f, ratioN)
        assertTrue(g.der <= 1f + 1e-5f && g.aba <= 1f + 1e-5f)
        assertEquals(1f, g.ancho * 1920 / (g.alto * 1080), 1e-3f)
    }

    @Test fun libreRedimensionaEsquinaYRespetaMinimo() {
        val r = R.redimensionar(RecorteNormalizado(), AsideroRecorte.SUP_IZQ, 0.2f, 0.3f, null)
        assertEquals(RecorteNormalizado(0.2f, 0.3f, 1f, 1f), r)
        val m = R.redimensionar(r, AsideroRecorte.SUP_IZQ, 5f, 5f, null)
        assertEquals(R.MINIMO, m.ancho, 1e-5f); assertEquals(R.MINIMO, m.alto, 1e-5f)
    }

    @Test fun marcoVistaCentraElRecorteYCubreElMarco() {
        // Cuadro 1920x1080 en lienzo 1000x1000; recorte cuadrado a la izquierda (0..0.5625 de ancho, alto completo).
        val r = RecorteNormalizado(0f, 0f, 0.5625f, 1f)
        val v = R.marcoVista(1000f, 1000f, r, 1920, 1080)
        // La caja del recorte (cuadrada) ocupa el lienzo entero y queda centrada.
        assertEquals(0f, v.x + r.izq * v.ancho, 1e-2f); assertEquals(1000f, r.ancho * v.ancho, 1e-1f)
        assertEquals(0f, v.y + r.arr * v.alto, 1e-2f); assertEquals(1000f, r.alto * v.alto, 1e-1f)
        // El cuadro completo conserva su proporción 16:9.
        assertEquals(1920f / 1080f, v.ancho / v.alto, 1e-3f)
        // Recorte completo = ajuste normal.
        val c = R.marcoVista(1000f, 1000f, RecorteNormalizado(), 1920, 1080)
        assertEquals(1000f, c.ancho, 1e-2f); assertEquals(562.5f, c.alto, 1e-2f)
        assertEquals(0f, R.marcoVista(0f, 10f, r, 1920, 1080).ancho)
    }

    @Test fun moverConVideoVaAlReveSinSalirDelCuadro() {
        val r = RecorteNormalizado(0.2f, 0.2f, 0.6f, 0.6f)
        val m = R.moverConVideo(r, 0.1f, -0.05f) // video a la derecha/arriba: el recorte a izquierda/abajo
        assertEquals(0.1f, m.izq, 1e-6f); assertEquals(0.25f, m.arr, 1e-6f); assertEquals(0.4f, m.ancho, 1e-6f)
        val tope = R.moverConVideo(r, 5f, -5f)
        assertEquals(0f, tope.izq, 1e-6f); assertEquals(0.6f, tope.arr, 1e-6f); assertEquals(1f, tope.aba, 1e-6f)
    }

    @Test fun escalarConVideoConservaRatioYNuncaDejaHuecos() {
        val r = RecorteNormalizado(0.25f, 0.25f, 0.75f, 0.5f) // ratio normalizado 2:1
        val acerca = R.escalarConVideo(r, 2f)
        assertEquals(0.25f, acerca.ancho, 1e-6f); assertEquals(0.125f, acerca.alto, 1e-6f)
        assertEquals(0.5f, (acerca.izq + acerca.der) / 2f, 1e-6f) // mismo centro
        val aleja = R.escalarConVideo(r, 0.01f)
        assertEquals(1f, aleja.ancho, 1e-6f); assertEquals(0.5f, aleja.alto, 1e-6f) // el lado mayor topa con el cuadro
        assertTrue(aleja.izq >= 0f && aleja.der <= 1f && aleja.arr >= 0f && aleja.aba <= 1f)
        val minimo = R.escalarConVideo(r, 1000f)
        assertEquals(R.MINIMO, minOf(minimo.ancho, minimo.alto), 1e-5f)
        assertEquals(r, R.escalarConVideo(r, 0f))
    }

    @Test fun visibleYAsideroConLimite() {
        // Cuadro 2000x1000 dibujado a x=-500 en un lienzo de 1000 de ancho: se ve de 0.25 a 0.75.
        val vis = R.visible(com.ojitos369.lumaloop.editor.logica.Marco(-500f, 0f, 2000f, 1000f), 1000f, 1000f)
        assertEquals(0.25f, vis.izq, 1e-6f); assertEquals(0.75f, vis.der, 1e-6f); assertEquals(1f, vis.aba, 1e-6f)
        val r = RecorteNormalizado(0.3f, 0.2f, 0.7f, 0.8f)
        val e = R.redimensionar(r, AsideroRecorte.DERECHA, 1f, 0f, null, vis)
        assertEquals(0.75f, e.der, 1e-6f)
        val i = R.redimensionar(r, AsideroRecorte.INF_DER, 1f, 1f, 1f, vis)
        assertTrue(i.der <= 0.75f + 1e-6f && i.aba <= 1f + 1e-6f)
    }

    @Test fun recorteMovidoConVideoSigueDandoMismoFormatoDeExportacion() {
        val ed = EdicionVideo(duracionMs = 1000, finMs = 1000, recorte = RecorteNormalizado(0f, 0f, 0.5f, 1f))
        val movido = ed.copy(recorte = R.moverConVideo(ed.recorte, -0.25f, 0f))
        assertEquals(R.dimensionesSalida(ed, 1920, 1080), R.dimensionesSalida(movido, 1920, 1080))
        assertEquals(960 to 1080, R.dimensionesSalida(movido, 1920, 1080))
        val ndc = R.ndc(R.pixeles(movido.recorte, 1920, 1080), 1920, 1080)
        assertEquals(-0.5f, ndc[0], 1e-6f); assertEquals(0.5f, ndc[1], 1e-6f); assertEquals(-1f, ndc[2], 1e-6f); assertEquals(1f, ndc[3], 1e-6f)
    }
}
