package com.ojitos369.lumaloop.editor

import androidx.compose.ui.geometry.Offset
import com.ojitos369.lumaloop.editor.logica.AjusteTono
import com.ojitos369.lumaloop.editor.logica.AjustesImagen
import com.ojitos369.lumaloop.editor.logica.FiltroGalaxy
import com.ojitos369.lumaloop.editor.logica.TonoGalaxy
import com.ojitos369.lumaloop.editor.HerramientaDibujo
import com.ojitos369.lumaloop.editor.TrazoDeco
import com.ojitos369.lumaloop.editor.logica.AsideroRecorte
import com.ojitos369.lumaloop.editor.logica.EdicionImagen
import com.ojitos369.lumaloop.editor.logica.FiltroImagen
import com.ojitos369.lumaloop.editor.logica.OperacionEdicion
import com.ojitos369.lumaloop.editor.logica.PilaHistorial
import com.ojitos369.lumaloop.editor.logica.ProporcionRecorte
import com.ojitos369.lumaloop.editor.logica.Punto
import com.ojitos369.lumaloop.editor.logica.RecorteNormalizado
import com.ojitos369.lumaloop.editor.logica.RectEntero
import com.ojitos369.lumaloop.editor.logica.TransformacionImagen
import com.ojitos369.lumaloop.editor.logica.Trazo
import com.ojitos369.lumaloop.editor.logica.ajustarRecorteAProporcion
import com.ojitos369.lumaloop.editor.logica.aplicarSombrasYRealces
import com.ojitos369.lumaloop.editor.logica.calcularInSampleSize
import com.ojitos369.lumaloop.editor.logica.componerMatrizColor
import com.ojitos369.lumaloop.editor.logica.dimensionesRotadas
import com.ojitos369.lumaloop.editor.logica.escalaEnderezado
import com.ojitos369.lumaloop.editor.logica.interpolarMatricesColor
import com.ojitos369.lumaloop.editor.logica.matrizBaseFiltro
import com.ojitos369.lumaloop.editor.logica.matrizIdentidad
import com.ojitos369.lumaloop.editor.logica.moverAsideroRecorte
import com.ojitos369.lumaloop.editor.logica.nombreConSufijoEditado
import com.ojitos369.lumaloop.editor.logica.rectPixelesDeRecorte
import com.ojitos369.lumaloop.editor.logica.rotarEdicion90Horario
import com.ojitos369.lumaloop.editor.logica.rotarRecorte90Horario
import com.ojitos369.lumaloop.editor.logica.rotarTrazos90Horario
import com.ojitos369.lumaloop.editor.logica.voltearEdicionHorizontal
import com.ojitos369.lumaloop.editor.logica.voltearRecorteHorizontal
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class EditorImagenTest {

    @Test fun recorteConProporcion1a1SobreImagenRectangular() {
        // Imagen 4000x3000 (4:3): un recorte 1:1 centrado debe medir 3000x3000 píxeles.
        val r = ajustarRecorteAProporcion(RecorteNormalizado(), ProporcionRecorte.R_1_1, 4000, 3000)
        val px = rectPixelesDeRecorte(r, 4000, 3000)
        assertEquals(3000, px.ancho)
        assertEquals(3000, px.alto)
        assertEquals(500, px.izq)
        assertEquals(0, px.arr)
    }

    @Test fun recorteConProporcion16a9Y4a3TrasRotacion90() {
        // Original 4000x3000 -> tras rotar 90° pasa a 3000x4000.
        val (w, h) = dimensionesRotadas(4000, 3000, 1)
        assertEquals(3000 to 4000, w to h)

        val r169 = ajustarRecorteAProporcion(RecorteNormalizado(), ProporcionRecorte.R_16_9, w, h)
        val px169 = rectPixelesDeRecorte(r169, w, h)
        assertEquals(16f / 9f, px169.ancho.toFloat() / px169.alto.toFloat(), 0.01f)
        assertEquals(3000, px169.ancho)

        val r43 = ajustarRecorteAProporcion(RecorteNormalizado(), ProporcionRecorte.R_4_3, w, h)
        val px43 = rectPixelesDeRecorte(r43, w, h)
        assertEquals(4f / 3f, px43.ancho.toFloat() / px43.alto.toFloat(), 0.01f)
    }

    @Test fun proporcionVerticalInvierte16a9EnPixeles() {
        val recorte = ajustarRecorteAProporcion(
            RecorteNormalizado(), ProporcionRecorte.R_16_9, 4000, 3000, vertical = true,
        )
        val px = rectPixelesDeRecorte(recorte, 4000, 3000)
        assertEquals(16f / 9f, px.alto.toFloat() / px.ancho.toFloat(), 0.01f)
    }

    @Test fun wallpaperUsaRatioDePantallaEnAmbasOrientaciones() {
        val horizontal = rectPixelesDeRecorte(
            ajustarRecorteAProporcion(RecorteNormalizado(), ProporcionRecorte.WALLPAPER, 4000, 3000, false, 2.222f),
            4000, 3000,
        )
        assertEquals(2.222f, horizontal.ancho.toFloat() / horizontal.alto.toFloat(), 0.01f)

        val vertical = rectPixelesDeRecorte(
            ajustarRecorteAProporcion(RecorteNormalizado(), ProporcionRecorte.WALLPAPER, 4000, 3000, true, 2.222f),
            4000, 3000,
        )
        assertEquals(2.222f, vertical.alto.toFloat() / vertical.ancho.toFloat(), 0.01f)
    }

    @Test fun proporcionLibreIgnoraOrientacion() {
        val completo = RecorteNormalizado()
        assertEquals(
            completo,
            ajustarRecorteAProporcion(completo, ProporcionRecorte.LIBRE, 4000, 3000, vertical = false, ratioPantalla = 2.222f),
        )
    }

    @Test fun rotarYVoltearRecorteConservaCoordenadas() {
        // Recorte en esquina superior izquierda [0..0.5, 0..0.25].
        val r = RecorteNormalizado(0f, 0f, 0.5f, 0.25f)
        // Rotar 90° horario -> esquina superior derecha [0.75..1, 0..0.5].
        val r90 = rotarRecorte90Horario(r)
        assertEquals(0.75f, r90.izq, 1e-5f)
        assertEquals(0f, r90.arr, 1e-5f)
        assertEquals(1f, r90.der, 1e-5f)
        assertEquals(0.5f, r90.aba, 1e-5f)

        // Cuatro rotaciones vuelven al mismo rectángulo.
        val r360 = rotarRecorte90Horario(rotarRecorte90Horario(rotarRecorte90Horario(r90)))
        assertEquals(r.izq, r360.izq, 1e-5f)
        assertEquals(r.arr, r360.arr, 1e-5f)
        assertEquals(r.der, r360.der, 1e-5f)
        assertEquals(r.aba, r360.aba, 1e-5f)

        // Volteo horizontal -> [0.5..1, 0..0.25].
        val rv = voltearRecorteHorizontal(r)
        assertEquals(0.5f, rv.izq, 1e-5f)
        assertEquals(1f, rv.der, 1e-5f)
        assertEquals(0f, rv.arr, 1e-5f)
        assertEquals(0.25f, rv.aba, 1e-5f)
    }

    @Test fun moverAsideroMantieneProporcionYLimites() {
        val inicial = RecorteNormalizado(0.125f, 0f, 0.875f, 1f) // 3000x3000 en 4000x3000
        val movido = moverAsideroRecorte(
            recorte = inicial,
            asidero = AsideroRecorte.INF_DER,
            dx = -0.2f,
            dy = -0.2f,
            proporcion = ProporcionRecorte.R_1_1,
            anchoImg = 4000,
            altoImg = 3000,
        )
        val px = rectPixelesDeRecorte(movido, 4000, 3000)
        assertEquals(px.ancho.toFloat(), px.alto.toFloat(), 2f)
        assertTrue(movido.izq >= 0f && movido.der <= 1f && movido.arr >= 0f && movido.aba <= 1f)

        // Mover el centro no debe salirse de [0..1].
        val empujado = moverAsideroRecorte(
            recorte = inicial,
            asidero = AsideroRecorte.CENTRO,
            dx = 5f,
            dy = -2f,
            proporcion = ProporcionRecorte.R_1_1,
            anchoImg = 4000,
            altoImg = 3000,
        )
        assertEquals(1f, empujado.der, 1e-5f)
        assertEquals(0f, empujado.arr, 1e-5f)
        assertEquals(inicial.ancho, empujado.ancho, 1e-5f)
    }

    @Test fun recorteNormalizadoEscalaDesdeVistaPreviaAOriginal() {
        val r = RecorteNormalizado(0.25f, 0.25f, 0.75f, 0.75f)
        val prev = rectPixelesDeRecorte(r, 1000, 800)
        val orig = rectPixelesDeRecorte(r, 4000, 3200)
        assertEquals(RectEntero(250, 200, 750, 600), prev)
        assertEquals(RectEntero(1000, 800, 3000, 2400), orig)
    }

    @Test fun escalaEnderezadoCubreEsquinas() {
        assertEquals(1f, escalaEnderezado(1000, 1000, 0f), 1e-5f)
        assertEquals(sqrt(2f), escalaEnderezado(1000, 1000, 45f), 1e-4f)
        assertTrue(escalaEnderezado(1600, 900, -15f) > 1.2f)
    }

    @Test fun inSampleSizeLimitaAVeinticuatroMegapixeles() {
        assertEquals(1, calcularInSampleSize(4000, 3000)) // 12 MP -> 1
        assertEquals(1, calcularInSampleSize(6000, 4000)) // 24 MP exactos -> 1
        assertEquals(2, calcularInSampleSize(8000, 6000)) // 48 MP -> /2 = 12 MP -> 2
        assertEquals(4, calcularInSampleSize(16000, 12000)) // 192 MP -> /4 = 12 MP -> 4
    }

    @Test fun matrizColorSinCambiosEsIdentidad() {
        val m = componerMatrizColor(FiltroImagen.ORIGINAL, 1f, AjustesImagen())
        assertArrayEquals(matrizIdentidad(), m, 1e-6f)
    }

    @Test fun interpolacionDeFiltroControlaIntensidad() {
        val sepia = matrizBaseFiltro(FiltroImagen.SEPIA)
        val cero = interpolarMatricesColor(matrizIdentidad(), sepia, 0f)
        val mitad = interpolarMatricesColor(matrizIdentidad(), sepia, 0.5f)
        val cien = interpolarMatricesColor(matrizIdentidad(), sepia, 1f)
        assertArrayEquals(matrizIdentidad(), cero, 1e-6f)
        assertArrayEquals(sepia, cien, 1e-6f)
        // A 50%, la componente R->R es el promedio entre 1.0 y 0.393.
        assertEquals((1f + 0.393f) / 2f, mitad[0], 1e-5f)
    }

    @Test fun composicionMatricesDeAjustesYFiltro() {
        // Saturación -1 convierte un rojo puro en gris luminancia (0.213).
        val gris = componerMatrizColor(FiltroImagen.ORIGINAL, 1f, AjustesImagen(saturacion = -1f))
        val rOut = gris[0] * 255f + gris[4]
        val gOut = gris[5] * 255f + gris[9]
        val bOut = gris[10] * 255f + gris[14]
        assertEquals(rOut, gOut, 1e-3f)
        assertEquals(gOut, bOut, 1e-3f)

        // Brillo +0.5 seguido de filtro cálido produce desplazamiento positivo y más rojo que azul.
        val combinado = componerMatrizColor(
            FiltroImagen.CALIDO,
            1f,
            AjustesImagen(brillo = 0.5f, contraste = 0.2f, calidez = 0.3f),
        )
        val neutro = 128f
        val r = combinado[0] * neutro + combinado[1] * neutro + combinado[2] * neutro + combinado[4]
        val b = combinado[10] * neutro + combinado[11] * neutro + combinado[12] * neutro + combinado[14]
        assertTrue("Rojo ($r) debe superar a azul ($b)", r > b)
        assertTrue("Brillo positivo debe aclarar el neutro ($r > 128)", r > 128f)
    }

    @Test fun sombrasYRealcesAfectanZonasOpuestas() {
        val oscuro = 0xFF141414.toInt() // RGB (20,20,20)
        val claro = 0xFFE6E6E6.toInt() // RGB (230,230,230)
        val pix = intArrayOf(oscuro, claro)
        aplicarSombrasYRealces(pix, sombras = 1f, realces = -1f)
        val rOscuro = (pix[0] ushr 16) and 0xFF
        val rClaro = (pix[1] ushr 16) and 0xFF
        assertTrue("Sombras +1 debe aclarar pixel oscuro (20 -> $rOscuro)", rOscuro > 20)
        assertTrue("Realces -1 debe oscurecer pixel claro (230 -> $rClaro)", rClaro < 230)
    }

    @Test fun pilaDeshacerRehacer() {
        val e0 = EdicionImagen()
        val e1 = e0.copy(filtro = FiltroGalaxy.PELICULA_VIVIDA)
        val e2 = e1.copy(tono = TonoGalaxy().con(AjusteTono.BRILLO, 40))
        val e3 = e1.copy(tono = TonoGalaxy().con(AjusteTono.CONTRASTE, -30))

        val pila = PilaHistorial(e0)
        assertFalse(pila.puedeDeshacer)
        assertFalse(pila.puedeRehacer)
        assertFalse(pila.registrar(e0)) // sin cambio no apila

        assertTrue(pila.registrar(e1))
        assertTrue(pila.registrar(e2))
        assertTrue(pila.puedeDeshacer)
        assertFalse(pila.puedeRehacer)

        assertEquals(e1, pila.deshacer())
        assertTrue(pila.puedeRehacer)
        assertEquals(e0, pila.deshacer())
        assertNull(pila.deshacer())
        assertEquals(e1, pila.rehacer())

        // Nueva rama limpia el futuro de rehacer.
        assertTrue(pila.registrar(e3))
        assertFalse(pila.puedeRehacer)
        assertEquals(e3, pila.actual)
        assertEquals(e1, pila.deshacer())
    }

    @Test fun operacionesYNombresDeCopia() {
        val ed = EdicionImagen(
            transformacion = TransformacionImagen(
                rotacion90 = 1,
                volteoHorizontal = true,
                enderezadoGrados = 12f,
                recorte = RecorteNormalizado(0.1f, 0.1f, 0.9f, 0.9f),
            ),
            filtro = FiltroGalaxy.PELICULA_MODERNA,
            intensidadFiltro = 0.7f,
            tono = TonoGalaxy().con(AjusteTono.SOMBRAS, 20),
            decoraciones = listOf(TrazoDeco(1, HerramientaDibujo.PLUMA, 0xFFFF0000.toInt(), 0.01f, listOf(Offset(0.2f, 0.3f)))),
        )
        assertTrue(ed.hayCambios)
        val ops = ed.operaciones()
        assertEquals(7, ops.size)
        assertTrue(ops[0] is OperacionEdicion.Rotar90)
        assertTrue(ops[6] is OperacionEdicion.Decorar)

        val rotada = rotarEdicion90Horario(ed).decoraciones.first() as TrazoDeco
        assertEquals(0.7f, rotada.puntos.first().x, 1e-5f)
        assertEquals(0.2f, rotada.puntos.first().y, 1e-5f)
        val trazosRotados = rotarTrazos90Horario(listOf(Trazo(listOf(Punto(0.2f, 0.3f)), 0, 0.01f)))
        assertEquals(0.7f, trazosRotados.first().puntos.first().x, 1e-5f)

        assertEquals("IMG_001_editado.jpg", nombreConSufijoEditado("IMG_001.jpg"))
        assertEquals("IMG_001_editado.jpg", nombreConSufijoEditado("IMG_001.heic", "jpg"))
        assertEquals("foto_editado.png", nombreConSufijoEditado("foto_editado.png"))
    }

    @Test fun rotacionYVolteoCombinadosEnEdicion() {
        val inicial = EdicionImagen(
            transformacion = TransformacionImagen(recorte = RecorteNormalizado(0f, 0f, 0.5f, 0.25f)),
        )
        // Volteo horizontal -> rot90=0, flip=true.
        val volteada = voltearEdicionHorizontal(inicial)
        assertTrue(volteada.transformacion.volteoHorizontal)
        assertEquals(0, volteada.transformacion.rotacionNormalizada)
        // Rotar 90° horario tras volteo debe usar paso inverso (3 = 270°) por no conmutatividad D4.
        val volteadaYRotada = rotarEdicion90Horario(volteada)
        assertEquals(3, volteadaYRotada.transformacion.rotacionNormalizada)
        assertTrue(volteadaYRotada.transformacion.volteoHorizontal)
    }
}
