package com.ojitos369.lumaloop.editor

import com.ojitos369.lumaloop.editor.datos.Danada
import com.ojitos369.lumaloop.editor.datos.EdicionEntidad
import com.ojitos369.lumaloop.editor.datos.EdicionesDao
import com.ojitos369.lumaloop.editor.datos.FormatoSalida
import com.ojitos369.lumaloop.editor.datos.Reemplazo
import com.ojitos369.lumaloop.editor.datos.RespaldoEntidad
import com.ojitos369.lumaloop.editor.datos.ReglasEdicion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicLong

class EdicionesTest {

    @Test fun formatoDeSalida() {
        assertEquals(FormatoSalida.COPIAR, ReglasEdicion.formato("image/jpeg", "image/jpg"))
        assertEquals(FormatoSalida.JPEG, ReglasEdicion.formato("image/jpeg", "image/png"))
        assertEquals(FormatoSalida.PNG, ReglasEdicion.formato("image/png", "image/jpeg"))
        assertEquals(FormatoSalida.WEBP, ReglasEdicion.formato("image/webp", "image/png"))
        assertNull(ReglasEdicion.formato("image/heic", "image/png"))
        assertNull(ReglasEdicion.formato("image/gif", "image/png"))
        assertNull(ReglasEdicion.formato("video/mp4", "image/png"))
    }

    /** Destino simulado: guarda lo último escrito; la salida puede fallar a la mitad. */
    private class Destino(var bytes: ByteArray) {
        var fallarTras = -1
        fun salida() = object : ByteArrayOutputStream() {
            override fun write(b: ByteArray, off: Int, len: Int) {
                if (fallarTras in 0..size()) throw IOException("disco lleno")
                super.write(b, off, minOf(len, if (fallarTras >= 0) fallarTras - size() else len))
                if (fallarTras in 0..size()) { bytes = toByteArray(); throw IOException("disco lleno") }
            }
            override fun close() { bytes = toByteArray() }
        }
    }

    @Test fun escrituraCompletaReemplaza() {
        val d = Destino("original".toByteArray())
        ReglasEdicion.escribirConRespaldo({ ByteArrayInputStream("editada".toByteArray()) }, { ByteArrayInputStream("original".toByteArray()) }, d::salida)
        assertArrayEquals("editada".toByteArray(), d.bytes)
    }

    @Test fun falloALaMitadRestauraElOriginal() {
        val orig = "original-completo".toByteArray()
        val d = Destino(orig)
        d.fallarTras = 3
        val datos: () -> InputStream = { ByteArrayInputStream("editada-larga".toByteArray()) }
        try {
            ReglasEdicion.escribirConRespaldo(datos, {
                d.fallarTras = -1 // la reescritura del respaldo sí sale
                ByteArrayInputStream(orig)
            }, d::salida)
            fail("debió fallar")
        } catch (_: IOException) {}
        assertArrayEquals(orig, d.bytes)
    }

    @Test fun sinPermisoNoTocaElArchivo() {
        val d = Destino("original".toByteArray())
        try {
            ReglasEdicion.escribirConRespaldo({ ByteArrayInputStream("x".toByteArray()) }, { ByteArrayInputStream("original".toByteArray()) }) {
                throw SecurityException("sin permiso")
            }
            fail("debió fallar")
        } catch (_: SecurityException) {}
        assertArrayEquals("original".toByteArray(), d.bytes)
    }

    @Test fun falloYRestauracionFallidaEsDanada() {
        val d = Destino("original".toByteArray())
        d.fallarTras = 3 // nunca deja de fallar: tampoco sale la restauración
        try {
            ReglasEdicion.escribirConRespaldo({ ByteArrayInputStream("editada-larga".toByteArray()) }, { ByteArrayInputStream("original".toByteArray()) }, d::salida)
            fail("debió fallar")
        } catch (_: Danada) {}
    }

    // ---- Núcleo del reemplazo con base y archivos simulados ----

    private class DaoFalso : EdicionesDao {
        val ediciones = mutableMapOf<String, EdicionEntidad>()
        val resp = mutableMapOf<Long, RespaldoEntidad>()
        override suspend fun edicion(id: String) = ediciones[id]
        override suspend fun pendientes() = ediciones.values.filter { it.estado == "pendiente" }.map { it.resultado }
        override suspend fun escribiendo() = ediciones.values.filter { it.estado == "escribiendo" }
        override suspend fun guardar(e: EdicionEntidad) { ediciones[e.resultado] = e }
        override suspend fun respaldo(id: Long) = resp[id]
        override suspend fun respaldos() = resp.values.toList()
        override suspend fun guardarRespaldo(r: RespaldoEntidad) { resp[r.medioId] = r }
        override suspend fun borrarRespaldo(id: Long) { resp.remove(id) }
    }

    @get:Rule val tmp = TemporaryFolder()

    private inner class Caso {
        val dao = DaoFalso()
        val dir = tmp.newFolder()
        val n = Reemplazo(dao, dir)
        val archivo = tmp.newFile().apply { writeText("original") }
        /** Escrituras que fallan a partir de la segunda (0 = todas bien). */
        var fallarDesde = 0
        var escrituras = 0
        val apartes = mutableListOf<String>()
        val destino = com.ojitos369.lumaloop.editor.datos.Destino(
            { if (archivo.exists()) archivo.inputStream() else null },
            {
                escrituras++
                val falla = fallarDesde in 1..escrituras
                object : java.io.FileOutputStream(archivo) {
                    override fun write(b: ByteArray, off: Int, len: Int) {
                        if (falla) { super.write(b, off, 1); throw IOException("disco lleno") }
                        super.write(b, off, len)
                    }
                }
            },
        )
        val aparte: (File) -> (() -> Unit)? = { f -> apartes += f.readText(); { apartes.removeAt(apartes.lastIndex); Unit } }
        fun resultado(t: String) = tmp.newFile().apply { writeText(t) }
        fun ed(r: String = "r1") = EdicionEntidad(r, "o1")
        suspend fun escribir(t: String, r: String = "r1") = n.escribir(ed(r), 7, "content://media/x/7", "image/jpeg", "a.jpg", destino, resultado(t), aparte)
    }

    @Test fun edicionAplicadaRespaldaYReemplaza() = runBlocking {
        val c = Caso()
        assertEquals("aplicada", c.escribir("editada"))
        assertEquals("editada", c.archivo.readText())
        val r = c.dao.resp[7]!!
        assertEquals("original", File(r.archivo).readText())
        assertEquals(ReglasEdicion.sha("editada".byteInputStream()), r.huella)
        assertEquals("aplicada", c.dao.ediciones["r1"]!!.estado)
        assertEquals(false, c.n.antes(7).exists())
    }

    @Test fun fallaEscrituraYRestauracionQuedaDanadaConRespaldo() = runBlocking {
        val c = Caso()
        c.fallarDesde = 1
        assertEquals("danada", c.escribir("editada"))
        assertEquals("danada", c.dao.ediciones["r1"]!!.estado)
        val r = c.dao.resp[7]!!
        assertEquals("original", File(r.archivo).readText()) // el respaldo sigue intacto
    }

    @Test fun trasDanadaRestaurarOriginalFunciona() = runBlocking {
        val c = Caso()
        c.fallarDesde = 1
        assertEquals("danada", c.escribir("editada"))
        c.fallarDesde = 0
        // El aviso manda a «Restaurar original»: no debe negarse por la huella ni guardar lo truncado.
        assertEquals("restaurado", c.n.restaurar(7, c.destino, c.aparte))
        assertEquals("original", c.archivo.readText())
        assertEquals(emptyList<String>(), c.apartes)
        assertNull(c.dao.resp[7])
    }

    @Test fun limpiarSoloBorraLoConfirmado() = runBlocking {
        val c = Caso()
        c.escribir("editada")
        val archivo = File(c.dao.resp[7]!!.archivo)
        c.n.limpiar { false } // consulta dudosa: no se toca
        assertEquals(true, archivo.isFile)
        c.n.limpiar { true }
        assertNull(c.dao.resp[7])
        assertEquals(false, archivo.exists())
    }

    @Test fun fallaEscrituraPeroRestauraQuedaFallidaSinRespaldo() = runBlocking {
        val c = Caso()
        // La escritura falla ya truncada; la restauración desde la copia previa sale.
        val dest = c.destino
        var k = 0
        val d = com.ojitos369.lumaloop.editor.datos.Destino(dest.leer) {
            k++
            if (k == 1) object : java.io.OutputStream() {
                override fun write(b: Int) = throw IOException("disco lleno")
            } else dest.escribir()
        }
        assertEquals("fallida", c.n.escribir(c.ed(), 7, "u", "image/jpeg", "a.jpg", d, c.resultado("editada"), c.aparte))
        assertEquals("original", c.archivo.readText())
        assertNull(c.dao.resp[7])
    }

    @Test fun respaldoFaltanteNoSeRecreaDesdeElEditado() = runBlocking {
        val c = Caso()
        c.archivo.writeText("ya-editada")
        c.dao.resp[7] = RespaldoEntidad(7, "u", "image/jpeg", "a.jpg", 0, "r0", File(c.dir, "originales/7").path)
        assertEquals("sin_respaldo", c.escribir("otra"))
        assertEquals("ya-editada", c.archivo.readText())
        assertEquals(false, File(c.dir, "originales/7").exists())
        assertEquals(0, c.escrituras)
    }

    @Test fun segundaEdicionGuardaLaPrimeraYConservaElOriginalVerdadero() = runBlocking {
        val c = Caso()
        c.escribir("edicion1")
        assertEquals("aplicada", c.escribir("edicion2", "r2"))
        assertEquals("edicion2", c.archivo.readText())
        assertEquals(listOf("edicion1"), c.apartes)
        assertEquals("original", File(c.dao.resp[7]!!.archivo).readText())
    }

    @Test fun reedicionDesdeElOriginalGuardaParametrosSinCopiaAparte() = runBlocking {
        val c = Caso()
        assertEquals("aplicada", c.n.escribir(c.ed(), 7, "u", "image/jpeg", "a.jpg", c.destino, c.resultado("recorte1"), c.aparte, "p1"))
        assertEquals("p1", c.n.guardada(7, c.destino)!!.second)
        assertEquals("original", c.n.guardada(7, c.destino)!!.first.readText())
        // Reabierta sobre el original: la versión anterior no se guarda aparte y los parámetros se actualizan.
        assertEquals("aplicada", c.n.escribir(c.ed("r2"), 7, "u", "image/jpeg", "a.jpg", c.destino, c.resultado("recorte2"), c.aparte, "p2", desdeOriginal = true))
        assertEquals("recorte2", c.archivo.readText())
        assertEquals(emptyList<String>(), c.apartes)
        assertEquals("p2", c.n.guardada(7, c.destino)!!.second)
        assertEquals("original", File(c.dao.resp[7]!!.archivo).readText())
    }

    @Test fun parametrosCaducanSiOtraEdicionOElUsuarioCambianElArchivo() = runBlocking {
        val c = Caso()
        c.n.escribir(c.ed(), 7, "u", "image/jpeg", "a.jpg", c.destino, c.resultado("recorte1"), c.aparte, "p1")
        // Edición sin parámetros (AI) sobre la ya editada: los parámetros ya no describen el archivo.
        assertEquals("aplicada", c.escribir("ai", "r2"))
        assertNull(c.n.guardada(7, c.destino))
        assertEquals(false, c.n.parametrosDe(7).exists())
        // Una segunda edición sin partir del original no guarda parámetros (serían relativos a lo ya editado).
        c.n.escribir(c.ed("r3"), 7, "u", "image/jpeg", "a.jpg", c.destino, c.resultado("otra"), c.aparte, "p3")
        assertNull(c.n.guardada(7, c.destino))
        // Cambio externo del archivo: tampoco valen.
        val d = Caso()
        d.n.escribir(d.ed(), 7, "u", "image/jpeg", "a.jpg", d.destino, d.resultado("recorte1"), d.aparte, "p1")
        d.archivo.writeText("cambiado fuera")
        assertNull(d.n.guardada(7, d.destino))
    }

    @Test fun reedicionSinRespaldoNoTomaLoEditadoComoOriginal() = runBlocking {
        val c = Caso()
        c.archivo.writeText("ya-editada")
        assertEquals("sin_respaldo", c.n.escribir(c.ed(), 7, "u", "image/jpeg", "a.jpg", c.destino, c.resultado("x"), c.aparte, "p", desdeOriginal = true))
        assertEquals("ya-editada", c.archivo.readText())
        assertNull(c.dao.resp[7])
    }

    @Test fun revertirSinCopiaVuelveAlOriginalYBorraParametros() = runBlocking {
        val c = Caso()
        c.n.escribir(c.ed(), 7, "u", "image/jpeg", "a.jpg", c.destino, c.resultado("recorte1"), c.aparte, "p1")
        assertEquals("restaurado", c.n.restaurar(7, c.destino) { {} })
        assertEquals("original", c.archivo.readText())
        assertEquals(emptyList<String>(), c.apartes)
        assertEquals(false, c.n.parametrosDe(7).exists())
        assertNull(c.n.guardada(7, c.destino))
    }

    @Test fun archivoCambiadoPorElUsuarioNoSeSobrescribe() = runBlocking {
        val c = Caso()
        c.escribir("edicion1")
        c.archivo.writeText("lo cambió el usuario")
        assertEquals("cambiado", c.escribir("edicion2", "r2"))
        assertEquals("lo cambió el usuario", c.archivo.readText())
        assertEquals(emptyList<String>(), c.apartes)
    }

    @Test fun reanudarAlArrancarRestauraLoQueHabia() = runBlocking {
        val c = Caso()
        // Simula muerte a la mitad: respaldo hecho, copia previa en disco, fila en `escribiendo`, archivo truncado.
        val r = File(c.dir, "originales/7").apply { parentFile.mkdirs(); writeText("original") }
        c.dao.resp[7] = RespaldoEntidad(7, "u", "image/jpeg", "a.jpg", 0, "r1", r.path, "h")
        c.n.antes(7).apply { parentFile.mkdirs(); writeText("original") }
        c.dao.guardar(c.ed().copy(estado = "escribiendo"))
        c.archivo.writeText("edi")
        assertEquals("fallida", c.n.reanudar(c.ed(), 7, c.destino))
        assertEquals("original", c.archivo.readText())
        assertNull(c.dao.resp[7]) // primera edición: el respaldo ya no hace falta
        assertEquals("fallida", c.dao.ediciones["r1"]!!.estado)
    }

    @Test fun reanudarSinPoderEscribirQuedaDanadaYConservaRespaldo() = runBlocking {
        val c = Caso()
        val r = File(c.dir, "originales/7").apply { parentFile.mkdirs(); writeText("original") }
        c.dao.resp[7] = RespaldoEntidad(7, "u", "image/jpeg", "a.jpg", 0, "r1", r.path, "h")
        c.dao.guardar(c.ed().copy(estado = "escribiendo"))
        c.fallarDesde = 1
        assertEquals("danada", c.n.reanudar(c.ed(), 7, c.destino))
        assertEquals("original", r.readText())
        assertEquals(Reemplazo.RESTAURANDO, c.dao.resp[7]!!.huella)
    }

    @Test fun restaurarGuardaLaEditadaYVuelveAlOriginal() = runBlocking {
        val c = Caso()
        c.escribir("editada")
        assertEquals("restaurado", c.n.restaurar(7, c.destino, c.aparte))
        assertEquals("original", c.archivo.readText())
        assertEquals(listOf("editada"), c.apartes)
        assertNull(c.dao.resp[7])
    }

    @Test fun restauracionFallidaNoBorraElRespaldo() = runBlocking {
        val c = Caso()
        c.escribir("editada")
        c.fallarDesde = c.escrituras + 1
        assertEquals("danada", c.n.restaurar(7, c.destino, c.aparte))
        val r = c.dao.resp[7]!!
        assertEquals("original", File(r.archivo).readText())
        assertEquals(Reemplazo.RESTAURANDO, r.huella)
        // Al reintentar (p. ej. al arrancar) ya no repite la copia aparte y termina.
        c.fallarDesde = 0
        assertEquals("restaurado", c.n.restaurar(7, c.destino, c.aparte))
        assertEquals("original", c.archivo.readText())
        assertEquals(listOf("editada"), c.apartes)
    }

}
