package com.ojitos369.lumaloop.editor

import androidx.compose.ui.geometry.Offset
import com.ojitos369.lumaloop.editor.logica.ColorPuntualImagen
import com.ojitos369.lumaloop.editor.logica.EdicionImagen
import com.ojitos369.lumaloop.editor.logica.conRecorteEdicion
import com.ojitos369.lumaloop.editor.logica.rotarRecorte90Horario
import com.ojitos369.lumaloop.editor.HerramientaDibujo
import com.ojitos369.lumaloop.editor.StickerDeco
import com.ojitos369.lumaloop.editor.TextoDeco
import com.ojitos369.lumaloop.editor.TrazoDeco
import com.ojitos369.lumaloop.editor.logica.OperacionEdicion
import com.ojitos369.lumaloop.editor.logica.PERSPECTIVA_MAXIMA
import com.ojitos369.lumaloop.editor.logica.ProporcionRecorte
import com.ojitos369.lumaloop.editor.logica.RecorteNormalizado
import com.ojitos369.lumaloop.editor.logica.TransformacionImagen
import com.ojitos369.lumaloop.editor.logica.ajustarRecorteAProporcion
import com.ojitos369.lumaloop.editor.logica.esquinasPerspectiva
import com.ojitos369.lumaloop.editor.logica.ratioEfectivo
import com.ojitos369.lumaloop.editor.logica.rotarEdicion90Horario
import com.ojitos369.lumaloop.editor.logica.voltearEdicionHorizontal
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorImagenGalaxyTest {
    private val w = 400f
    private val h = 300f

    @Test fun perspectivaCeroEsElRectanguloCompleto() {
        assertArrayEquals(floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), esquinasPerspectiva(w, h, 0f, 0f), 1e-4f)
    }

    @Test fun perspectivaHorizontalEstrechaSoloElBordeDerechoOIzquierdo() {
        val m = PERSPECTIVA_MAXIMA * h / 2f
        // +100: borde derecho recortado arriba y abajo; izquierdo intacto.
        assertArrayEquals(floatArrayOf(0f, 0f, w, m, w, h - m, 0f, h), esquinasPerspectiva(w, h, 100f, 0f), 1e-3f)
        // -50: borde izquierdo con la mitad del recorte.
        val m2 = m / 2f
        assertArrayEquals(floatArrayOf(0f, m2, w, 0f, w, h, 0f, h - m2), esquinasPerspectiva(w, h, -50f, 0f), 1e-3f)
    }

    @Test fun perspectivaVerticalEstrechaInferiorOSuperior() {
        val m = PERSPECTIVA_MAXIMA * w / 2f
        assertArrayEquals(floatArrayOf(0f, 0f, w, 0f, w - m, h, m, h), esquinasPerspectiva(w, h, 0f, 100f), 1e-3f)
        assertArrayEquals(floatArrayOf(m, 0f, w - m, 0f, w, h, 0f, h), esquinasPerspectiva(w, h, 0f, -100f), 1e-3f)
    }

    @Test fun perspectivaCombinadaQuedaDentroYSeAcota() {
        val e = esquinasPerspectiva(w, h, 300f, -300f) // se acota a ±100
        assertArrayEquals(esquinasPerspectiva(w, h, 100f, -100f), e, 1e-4f)
        for (i in 0 until 4) {
            assertTrue(e[2 * i] in 0f..w)
            assertTrue(e[2 * i + 1] in 0f..h)
        }
    }

    @Test fun perspectivaCuentaComoCambioYOperacion() {
        val ed = EdicionImagen(transformacion = TransformacionImagen(perspectivaH = 20f))
        assertTrue(ed.hayCambios)
        assertTrue(ed.operaciones().single() is OperacionEdicion.Perspectiva)
        assertFalse(EdicionImagen(transformacion = TransformacionImagen(perspectivaV = 0.2f)).hayCambios)
    }

    @Test fun rotarYVoltearConservanLaPerspectivaSobreLaImagen() {
        val ed = EdicionImagen(transformacion = TransformacionImagen(perspectivaH = 40f, perspectivaV = -10f))
        val rot = rotarEdicion90Horario(ed).transformacion
        assertEquals(10f, rot.perspectivaH, 1e-4f)
        assertEquals(40f, rot.perspectivaV, 1e-4f)
        // Cuatro giros regresan al inicio.
        var e = ed
        repeat(4) { e = rotarEdicion90Horario(e) }
        assertEquals(40f, e.transformacion.perspectivaH, 1e-4f)
        assertEquals(-10f, e.transformacion.perspectivaV, 1e-4f)
        val volt = voltearEdicionHorizontal(ed).transformacion
        assertEquals(-40f, volt.perspectivaH, 1e-4f)
        assertEquals(-10f, volt.perspectivaV, 1e-4f)
    }

    @Test fun proporcionOriginalUsaElCuadroCompleto() {
        assertNull(ratioEfectivo(ProporcionRecorte.ORIGINAL, false, 2f))
        assertEquals(4f / 3f, ratioEfectivo(ProporcionRecorte.ORIGINAL, true, 2f, 4f / 3f)!!, 1e-5f)
        val r = ajustarRecorteAProporcion(RecorteNormalizado(0.2f, 0.2f, 0.6f, 0.5f), ProporcionRecorte.ORIGINAL, 4000, 3000)
        assertTrue(r.esCompleto)
        // Los valores previos del enum no cambian de posición (los usa también el editor de video).
        assertEquals(
            listOf("LIBRE", "R_1_1", "R_4_3", "R_16_9", "WALLPAPER", "ORIGINAL"),
            ProporcionRecorte.entries.map { it.name },
        )
    }

    @Test fun decoracionesRotanYVoltanConLaImagen() {
        val ed = EdicionImagen(
            decoraciones = listOf(
                TrazoDeco(1, HerramientaDibujo.PLUMA, -1, 0.01f, listOf(Offset(0.2f, 0.3f))),
                StickerDeco(2, "😀", Offset(0.1f, 0.4f), 1f, 10f),
                TextoDeco(3, "hola", -1, false, Offset(0.9f, 0.5f), 1f, -5f),
            ),
        )
        val rot = rotarEdicion90Horario(ed).decoraciones
        assertEquals(Offset(0.7f, 0.2f), (rot[0] as TrazoDeco).puntos.first())
        val st = rot[1] as StickerDeco
        assertEquals(0.6f, st.centro.x, 1e-5f); assertEquals(0.1f, st.centro.y, 1e-5f)
        assertEquals(100f, st.rotacion, 1e-4f)
        val vol = voltearEdicionHorizontal(ed).decoraciones
        assertEquals(0.1f, (vol[2] as TextoDeco).centro.x, 1e-5f)
        assertEquals(5f, (vol[2] as TextoDeco).rotacion, 1e-4f)
        // Cuatro rotaciones regresan al estado original (posiciones).
        var r = ed
        repeat(4) { r = rotarEdicion90Horario(r) }
        assertEquals(0.2f, (r.decoraciones[0] as TrazoDeco).puntos.first().x, 1e-5f)
        assertEquals(0.3f, (r.decoraciones[0] as TrazoDeco).puntos.first().y, 1e-5f)
    }

    @Test fun decoracionRelativaAlRecorteSigueAlRecorteAlRotar() {
        // Un punto en el recorte rotado debe caer en el mismo sitio del cuadro que el punto rotado.
        val rec = RecorteNormalizado(0.1f, 0.2f, 0.6f, 0.9f)
        val p = Offset(0.25f, 0.5f)
        val full = Offset(rec.izq + p.x * rec.ancho, rec.arr + p.y * rec.alto)
        val fullRot = Offset(1f - full.y, full.x)
        val recRot = rotarRecorte90Horario(rec)
        val ed = rotarEdicion90Horario(
            EdicionImagen(
                transformacion = TransformacionImagen(recorte = rec),
                decoraciones = listOf(StickerDeco(1, "x", p)),
            ),
        )
        val c = (ed.decoraciones[0] as StickerDeco).centro
        assertEquals(fullRot.x, recRot.izq + c.x * recRot.ancho, 1e-5f)
        assertEquals(fullRot.y, recRot.arr + c.y * recRot.alto, 1e-5f)
    }

    @Test fun cambiarRecorteReubicaDecoracionesSinMoverlasSobreLaImagen() {
        val ed = EdicionImagen(decoraciones = listOf(TrazoDeco(1, HerramientaDibujo.PLUMA, -1, 0.02f, listOf(Offset(0.5f, 0.5f)))))
        val nuevo = RecorteNormalizado(0.25f, 0.25f, 0.75f, 0.75f)
        val rec = conRecorteEdicion(ed, nuevo, 1000, 1000)
        val t = rec.decoraciones[0] as TrazoDeco
        assertEquals(Offset(0.5f, 0.5f), t.puntos.first())
        assertEquals(0.04f, t.grosor, 1e-5f) // el lado menor se redujo a la mitad
        val vuelta = conRecorteEdicion(rec, RecorteNormalizado(), 1000, 1000).decoraciones[0] as TrazoDeco
        assertEquals(0.02f, vuelta.grosor, 1e-5f)
        assertEquals(nuevo, rec.transformacion.recorte)
    }

    @Test fun colorPuntualYDecoracionesCuentanComoCambios() {
        assertFalse(EdicionImagen().hayCambios)
        assertTrue(EdicionImagen(colorPuntual = ColorPuntualImagen(120f)).hayCambios)
        assertTrue(EdicionImagen(decoraciones = listOf(StickerDeco(1, "x", Offset(0.5f, 0.5f)))).hayCambios)
    }
}
