package com.ojitos369.lumaloop.editor

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DecoracionesTest {

    @Test
    fun agregarActualizarYEliminarDecoraciones() {
        val trazo = TrazoDeco(
            id = 1L,
            herramienta = HerramientaDibujo.PLUMA,
            color = COLORES_DECORACION[2],
            grosor = 0.015f,
            puntos = listOf(Offset(0.1f, 0.2f), Offset(0.4f, 0.5f)),
        )
        val sticker = StickerDeco(id = 2L, emoji = "⭐", centro = Offset(0.5f, 0.5f))
        val texto = TextoDeco(
            id = 3L,
            texto = "Hola",
            color = COLORES_DECORACION[0],
            conFondo = true,
            centro = Offset(0.5f, 0.25f),
        )

        var lista = agregarDecoracion(emptyList(), trazo)
        lista = agregarDecoracion(lista, sticker)
        lista = agregarDecoracion(lista, texto)

        assertEquals(3, lista.size)
        assertEquals(4L, siguienteIdDecoracion(lista))

        val textoEditado = texto.copy(texto = "Adiós", conFondo = false)
        lista = actualizarDecoracion(lista, textoEditado)
        assertEquals("Adiós", (lista[2] as TextoDeco).texto)
        assertFalse((lista[2] as TextoDeco).conFondo)

        // Agregar con un id existente reemplaza sin duplicar.
        lista = agregarDecoracion(lista, sticker.copy(escala = 1.8f))
        assertEquals(3, lista.size)
        assertEquals(1.8f, (lista[1] as StickerDeco).escala, 1e-5f)

        lista = eliminarDecoracion(lista, 2L)
        assertEquals(2, lista.size)
        assertTrue(lista.none { it.id == 2L })
    }

    @Test
    fun pilaDibujoDeshacerRehacerYCapacidad() {
        val pila = PilaDibujo(capacidad = 3)
        assertFalse(pila.puedeDeshacer)
        assertFalse(pila.puedeRehacer)
        assertNull(pila.deshacer())
        assertNull(pila.rehacer())

        val s1 = listOf(TrazoDeco(1L, HerramientaDibujo.PLUMA, 0xFFFFFFFF.toInt(), 0.01f, listOf(Offset(0.1f, 0.1f))))
        val s2 = s1 + TrazoDeco(2L, HerramientaDibujo.RESALTADOR, 0xFFFF0000.toInt(), 0.02f, listOf(Offset(0.2f, 0.2f)))
        val s3 = s2 + TrazoDeco(3L, HerramientaDibujo.MOSAICO, 0, 0.03f, listOf(Offset(0.3f, 0.3f)))
        val s4 = s3 + TrazoDeco(4L, HerramientaDibujo.PLUMA, 0xFF000000.toInt(), 0.01f, listOf(Offset(0.4f, 0.4f)))

        assertTrue(pila.registrar(s1))
        assertFalse(pila.registrar(s1)) // Igual al actual: se ignora.
        assertTrue(pila.registrar(s2))
        assertTrue(pila.registrar(s3))
        assertTrue(pila.registrar(s4))

        assertEquals(s4, pila.actual)
        assertTrue(pila.puedeDeshacer)

        assertEquals(s3, pila.deshacer())
        assertEquals(s2, pila.deshacer())
        assertEquals(s1, pila.deshacer())
        // Por capacidad=3 se descartó el estado vacío inicial.
        assertFalse(pila.puedeDeshacer)

        assertTrue(pila.puedeRehacer)
        assertEquals(s2, pila.rehacer())

        // Un registro nuevo descarta la rama futura (s3, s4).
        val sNuevo = listOf(StickerDeco(9L, "🔥", Offset(0.5f, 0.5f)))
        assertTrue(pila.registrar(sNuevo))
        assertFalse(pila.puedeRehacer)
        assertEquals(sNuevo, pila.actual)
    }

    @Test
    fun conversionPuntoNormalizadoAPixelYViceversa() {
        val pNorm = Offset(0.25f, 0.5f)
        val px = normalizadoAPixel(pNorm, 1000f, 2000f)
        assertEquals(250f, px.x, 1e-4f)
        assertEquals(1000f, px.y, 1e-4f)

        val vuelta = pixelANormalizado(px, 1000f, 2000f)
        assertEquals(0.25f, vuelta.x, 1e-4f)
        assertEquals(0.5f, vuelta.y, 1e-4f)

        // Acotado fuera de bordes y tamaño inválido.
        val acotado = pixelANormalizado(Offset(-50f, 3000f), 1000f, 2000f)
        assertEquals(0f, acotado.x, 1e-5f)
        assertEquals(1f, acotado.y, 1e-5f)
        assertEquals(Offset.Zero, pixelANormalizado(Offset(10f, 10f), 0f, 100f))

        assertEquals(15f, grosorAPixeles(0.015f, 1000f, 2000f), 1e-4f)
        assertEquals(20f, tamanoBloqueMosaicoPx(1000f, 2000f), 1e-4f)
    }

    @Test
    fun borradorEliminaSoloTrazosTocados() {
        val trazoCerca = TrazoDeco(
            id = 1L,
            herramienta = HerramientaDibujo.PLUMA,
            color = 0xFFFFFFFF.toInt(),
            grosor = 0.01f,
            puntos = listOf(Offset(0.1f, 0.5f), Offset(0.9f, 0.5f)),
        )
        val trazoLejos = TrazoDeco(
            id = 2L,
            herramienta = HerramientaDibujo.RESALTADOR,
            color = 0xFFFFC107.toInt(),
            grosor = 0.02f,
            puntos = listOf(Offset(0.1f, 0.1f), Offset(0.2f, 0.1f)),
        )
        val stickerEnCentro = StickerDeco(id = 3L, emoji = "✨", centro = Offset(0.5f, 0.5f))

        val lista = listOf(trazoCerca, trazoLejos, stickerEnCentro)
        val trasBorrar = borrarTrazosEnPunto(lista, Offset(0.5f, 0.505f), 1000f, 1000f)

        assertEquals(2, trasBorrar.size)
        assertFalse(trasBorrar.any { it.id == 1L })
        assertTrue(trasBorrar.any { it.id == 2L })
        assertTrue(trasBorrar.any { it.id == 3L })
    }

    @Test
    fun celdasMosaicoYHitTestingDeMovibles() {
        val celdas = celdasMosaicoDeTrazo(
            puntos = listOf(Offset(0.5f, 0.5f), Offset(0.55f, 0.5f)),
            grosor = 0.03f,
            ancho = 1000f,
            alto = 1000f,
        )
        assertTrue(celdas.isNotEmpty())
        assertTrue(celdas.all { (c, f) -> c in 0..49 && f in 0..49 })

        val fondo = StickerDeco(1L, "😀", Offset(0.5f, 0.5f), escala = 1f, rotacion = 0f)
        val texto = TextoDeco(2L, "Botlery", 0xFFFFFFFF.toInt(), true, Offset(0.5f, 0.5f), escala = 1f, rotacion = 45f)
        val trazo = TrazoDeco(3L, HerramientaDibujo.PLUMA, 0xFFFFFFFF.toInt(), 0.02f, listOf(Offset(0.5f, 0.5f)))

        // El texto está encima del sticker y los trazos se ignoran.
        val hit = buscarDecoracionMovibleEnPunto(listOf(fondo, texto, trazo), Offset(0.5f, 0.5f), 1000f, 1000f)
        assertEquals(2L, hit?.id)

        assertTrue(enZonaPapelera(Offset(0.5f, 0.9f)))
        assertFalse(enZonaPapelera(Offset(0.1f, 0.9f)))
        assertFalse(enZonaPapelera(Offset(0.5f, 0.5f)))

        assertEquals(-20f, normalizarAnguloDelta(340f), 1e-4f)
        assertEquals(20f, normalizarAnguloDelta(-340f), 1e-4f)
    }

    @Test
    fun catalogosDeColoresYEmojisCumplenRequisitos() {
        assertEquals(8, COLORES_DECORACION.size)
        assertTrue(EMOJIS_DECORACION.size >= 48)
        assertEquals(EMOJIS_DECORACION.size, EMOJIS_DECORACION.toSet().size)
    }

    @Test
    fun proporcionesEscalablesEntreResoluciones() {
        val p = Offset(0.3f, 0.7f)
        val pBaja = normalizadoAPixel(p, 360f, 640f)
        val pMedia = normalizadoAPixel(p, 1080f, 1920f)
        val pAlta = normalizadoAPixel(p, 2160f, 3840f)

        assertEquals(pBaja.x * 3f, pMedia.x, 1e-4f)
        assertEquals(pBaja.y * 3f, pMedia.y, 1e-4f)
        assertEquals(pMedia.x * 2f, pAlta.x, 1e-4f)
        assertEquals(pMedia.y * 2f, pAlta.y, 1e-4f)

        val gBaja = grosorAPixeles(0.02f, 360f, 640f)
        val gMedia = grosorAPixeles(0.02f, 1080f, 1920f)
        val gAlta = grosorAPixeles(0.02f, 2160f, 3840f)
        assertEquals(gBaja * 3f, gMedia, 1e-4f)
        assertEquals(gMedia * 2f, gAlta, 1e-4f)

        val bBaja = tamanoBloqueMosaicoPx(360f, 640f)
        val bAlta = tamanoBloqueMosaicoPx(2160f, 3840f)
        assertEquals(bBaja * 6f, bAlta, 1e-4f)

        // La rejilla de mosaico conserva la misma cantidad aproximada de bloques relativos al lado.
        val trazo = listOf(Offset(0.2f, 0.2f), Offset(0.8f, 0.8f))
        val cBaja = celdasMosaicoDeTrazo(trazo, 0.02f, 360f, 640f)
        val cAlta = celdasMosaicoDeTrazo(trazo, 0.02f, 2160f, 3840f)
        assertEquals(cBaja.size, cAlta.size)
    }
}
