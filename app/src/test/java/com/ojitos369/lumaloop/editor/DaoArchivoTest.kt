package com.ojitos369.lumaloop.editor

import com.ojitos369.lumaloop.editor.datos.DaoArchivo
import com.ojitos369.lumaloop.editor.datos.EdicionEntidad
import com.ojitos369.lumaloop.editor.datos.RespaldoEntidad
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DaoArchivoTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun respaldosYEscrituraSobrevivenAlReabrir() = runBlocking {
        val f = File(tmp.root, "e/ediciones.json")
        val r = RespaldoEntidad(7, "content://media/external/images/media/7", "image/jpeg", "a.jpg", 1, "local:7:1", "/x/7", "abc")
        DaoArchivo(f).apply {
            guardarRespaldo(r)
            guardar(EdicionEntidad("r1", "o1", estado = "escribiendo"))
            guardar(EdicionEntidad("r2", "o2", estado = "aplicada"))
        }
        val d = DaoArchivo(f)
        assertEquals(r, d.respaldo(7))
        assertEquals(listOf("r1"), d.escribiendo().map { it.resultado })
        assertNull(d.edicion("r2"))
        d.guardar(EdicionEntidad("r1", "o1", estado = "aplicada"))
        d.borrarRespaldo(7)
        val e = DaoArchivo(f)
        assertNull(e.respaldo(7))
        assertEquals(emptyList<EdicionEntidad>(), e.escribiendo())
    }

    @Test fun archivoRotoEmpiezaVacio() = runBlocking {
        val f = tmp.newFile().apply { writeText("{roto") }
        assertEquals(emptyList<RespaldoEntidad>(), DaoArchivo(f).respaldos())
    }
}
