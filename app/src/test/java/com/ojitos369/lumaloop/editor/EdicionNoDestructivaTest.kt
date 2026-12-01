package com.ojitos369.lumaloop.editor

import androidx.compose.ui.geometry.Offset
import com.ojitos369.lumaloop.editor.logica.AjusteTono
import com.ojitos369.lumaloop.editor.logica.ColorPuntualImagen
import com.ojitos369.lumaloop.editor.logica.EdicionGuardada
import com.ojitos369.lumaloop.editor.logica.EdicionImagen
import com.ojitos369.lumaloop.editor.logica.FiltroGalaxy
import com.ojitos369.lumaloop.editor.logica.ParametrosEdicion
import com.ojitos369.lumaloop.editor.logica.ProporcionRecorte
import com.ojitos369.lumaloop.editor.logica.RecorteNormalizado
import com.ojitos369.lumaloop.editor.logica.TonoGalaxy
import com.ojitos369.lumaloop.editor.logica.TransformacionImagen
import com.ojitos369.lumaloop.editor.HerramientaDibujo
import com.ojitos369.lumaloop.editor.StickerDeco
import com.ojitos369.lumaloop.editor.TextoDeco
import com.ojitos369.lumaloop.editor.TrazoDeco
import com.ojitos369.lumaloop.editor.esClaveDeMedio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EdicionNoDestructivaTest {
    private val completa = EdicionGuardada(
        EdicionImagen(
            transformacion = TransformacionImagen(
                rotacion90 = 3,
                volteoHorizontal = true,
                enderezadoGrados = -7.35f,
                recorte = RecorteNormalizado(0.1f, 0.123456f, 0.9f, 0.77f),
                proporcion = ProporcionRecorte.entries.last(),
                vertical = true,
                perspectivaH = 12.5f,
                perspectivaV = -40f,
            ),
            filtro = FiltroGalaxy.entries.last(),
            intensidadFiltro = 0.42f,
            tono = TonoGalaxy(mapOf(AjusteTono.BRILLO to 30, AjusteTono.SOMBRAS to -55)),
            colorPuntual = ColorPuntualImagen(210f, 44f),
            decoraciones = listOf(
                TrazoDeco(1, HerramientaDibujo.MOSAICO, 0xFFE53935.toInt(), 0.012f, listOf(Offset(0.1f, 0.2f), Offset(0.3f, 0.45f))),
                StickerDeco(2, "🔥", Offset(0.5f, 0.5f), 1.7f, 33f),
                TextoDeco(3, "hola \"mundo\"\nñ", 0xFF000000.toInt(), true, Offset(0.25f, 0.75f), 0.8f, -12f),
            ),
        ),
        escala = 0.5f,
    )

    @Test fun parametrosIdaYVueltaSonIguales() {
        assertEquals(completa, ParametrosEdicion.decodificar(ParametrosEdicion.codificar(completa)))
    }

    @Test fun soloRecorteIdaYVuelta() {
        val g = EdicionGuardada(EdicionImagen(TransformacionImagen(recorte = RecorteNormalizado(0f, 0.25f, 1f, 0.75f))))
        val d = ParametrosEdicion.decodificar(ParametrosEdicion.codificar(g))!!
        assertEquals(g, d)
        // Al reabrir, el recorte se puede ampliar de nuevo: se parte del original con el área previa.
        assertFalse(d.edicion.transformacion.recorte.esCompleto)
        assertTrue(d.edicion.hayCambios)
    }

    @Test fun textoInvalidoOVersionDistintaEsNulo() {
        assertNull(ParametrosEdicion.decodificar(""))
        assertNull(ParametrosEdicion.decodificar("{roto"))
        assertNull(ParametrosEdicion.decodificar(ParametrosEdicion.codificar(completa).replace("\"v\":1", "\"v\":99")))
        assertNull(ParametrosEdicion.decodificar(ParametrosEdicion.codificar(completa).replace("\"trazo\"", "\"otro\"")))
    }

    @Test fun claveDeCacheDelMedio() {
        val u = "content://media/external/images/media/7"
        assertTrue(esClaveDeMedio(u, 7, u)) // visor: carga por URI
        assertTrue(esClaveDeMedio("$u@1080", 7, u))
        assertTrue(esClaveDeMedio("m:7:1700000000:320", 7, u)) // miniatura de la rejilla
        assertFalse(esClaveDeMedio("m:70:1700000000:320", 7, u))
        assertFalse(esClaveDeMedio("${u}0", 7, u)) // id 70
        assertFalse(esClaveDeMedio("m:17:1:320", 7, u))
    }
}
