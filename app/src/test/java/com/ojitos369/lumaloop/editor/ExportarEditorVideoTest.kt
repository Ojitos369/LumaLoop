package com.ojitos369.lumaloop.editor

import androidx.media3.common.util.Size
import androidx.media3.effect.Crop
import com.ojitos369.lumaloop.editor.logica.RecorteNormalizado
import com.ojitos369.lumaloop.editor.EdicionVideo
import com.ojitos369.lumaloop.editor.ExportarEditorVideo
import org.junit.Assert.assertEquals
import org.junit.Test

/** Lo que se manda a Transformer lleva el recorte de tiempo y de cuadro de la edición (Guardar y Guardar copia). */
class ExportarEditorVideoTest {
    @Test fun recorteDeTiempoYCuadroLleganATransformer() {
        // Cuadro vertical 720×1280 recortado a la proporción de pantalla (596 de ancho), tramo 1–5 s de 9,3 s.
        val e = EdicionVideo(
            duracionMs = 9_300, inicioMs = 1_000, finMs = 5_000,
            recorte = RecorteNormalizado(62f / 720, 0f, 658f / 720, 1f),
        )
        val item = ExportarEditorVideo.editado("file:///v.mp4", e, 720 to 1280)
        val clip = item.mediaItem.clippingConfiguration
        assertEquals(1_000L, clip.startPositionMs)
        assertEquals(5_000L, clip.endPositionMs)
        val crop = item.effects.videoEffects.filterIsInstance<Crop>().single()
        assertEquals(Size(596, 1280), crop.configure(720, 1280))
    }
}
