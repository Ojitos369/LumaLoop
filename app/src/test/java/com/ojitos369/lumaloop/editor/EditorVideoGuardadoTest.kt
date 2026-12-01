package com.ojitos369.lumaloop.editor

import androidx.compose.ui.geometry.Offset
import com.ojitos369.lumaloop.editor.logica.AjusteTono
import com.ojitos369.lumaloop.editor.logica.EdicionGuardada
import com.ojitos369.lumaloop.editor.logica.EdicionImagen
import com.ojitos369.lumaloop.editor.logica.FiltroGalaxy
import com.ojitos369.lumaloop.editor.logica.ParametrosEdicion
import com.ojitos369.lumaloop.editor.logica.ProporcionRecorte
import com.ojitos369.lumaloop.editor.logica.RecorteNormalizado
import com.ojitos369.lumaloop.editor.logica.TonoGalaxy
import com.ojitos369.lumaloop.editor.CodecVideo
import com.ojitos369.lumaloop.editor.EdicionVideo
import com.ojitos369.lumaloop.editor.HerramientaDibujo
import com.ojitos369.lumaloop.editor.ModoAudioVideo
import com.ojitos369.lumaloop.editor.ParametrosVideo
import com.ojitos369.lumaloop.editor.RecorteVideo
import com.ojitos369.lumaloop.editor.StickerDeco
import com.ojitos369.lumaloop.editor.TrazoDeco
import com.ojitos369.lumaloop.editor.VideoGuardado
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorVideoGuardadoTest {
    private val completa = VideoGuardado(
        EdicionVideo(
            duracionMs = 12_345, inicioMs = 500, finMs = 9_000, velocidad = 1.5f, silenciar = false, rotacion = 90,
            modoAudio = ModoAudioVideo.SILENCIO, recorte = RecorteNormalizado(0.1f, 0.2f, 0.8f, 0.9f),
            proporcion = ProporcionRecorte.R_16_9, vertical = true, proporcionOriginal = false, volteado = true,
            enderezado = -12.5f, perspectivaH = 20f, perspectivaV = -30f, volumen = 40, ladoCortoSalida = 720,
            codec = CodecVideo.HEVC, filtro = FiltroGalaxy.entries.last(), intensidadFiltro = 0.6f,
            tono = TonoGalaxy(mapOf(AjusteTono.BRILLO to 25, AjusteTono.CONTRASTE to -10)),
            decoraciones = listOf(
                TrazoDeco(1, HerramientaDibujo.PLUMA, 0xFF00FF00.toInt(), 0.02f, listOf(Offset(0.1f, 0.2f), Offset(0.3f, 0.4f))),
                StickerDeco(2, "😀", Offset(0.5f, 0.5f), 1.2f, 15f),
            ),
        ),
        ancho = 1920, alto = 1080,
    )

    @Test fun idaYVueltaConTodosLosCampos() {
        val json = ParametrosVideo.codificar(completa)!!
        assertEquals(completa, ParametrosVideo.decodificar(json))
    }

    @Test fun ladoNuloYEdicionMinima() {
        val g = VideoGuardado(EdicionVideo(5_000), 640, 480)
        assertEquals(g, ParametrosVideo.decodificar(ParametrosVideo.codificar(g)!!))
    }

    @Test fun audioDeReemplazoNoSeGuarda() {
        val e = completa.edicion.copy(modoAudio = ModoAudioVideo.REEMPLAZO, audioReemplazoUri = "content://x/1")
        assertNull(ParametrosVideo.codificar(completa.copy(edicion = e)))
    }

    @Test fun textoDeImagenOBasuraNoEsVideo() {
        assertNull(ParametrosVideo.decodificar(ParametrosEdicion.codificar(EdicionGuardada(EdicionImagen()))))
        assertNull(ParametrosVideo.decodificar("{basura"))
        assertNull(ParametrosVideo.decodificar(ParametrosVideo.codificar(completa)!!.replace("\"v\":1", "\"v\":99")))
    }

    @Test fun orientacionPorDefectoSegunCuadroRotado() {
        assertFalse(RecorteVideo.verticalPorDefecto(1920, 1080, 0))
        assertTrue(RecorteVideo.verticalPorDefecto(1920, 1080, 90))
        assertTrue(RecorteVideo.verticalPorDefecto(1080, 1920, 0))
        assertFalse(RecorteVideo.verticalPorDefecto(1080, 1920, 270))
        assertTrue(RecorteVideo.verticalPorDefecto(1000, 1000, 0))
    }
}
