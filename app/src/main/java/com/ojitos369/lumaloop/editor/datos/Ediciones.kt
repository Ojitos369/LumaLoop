package com.ojitos369.lumaloop.editor.datos

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.ojitos369.lumaloop.ui.utils.MediaStoreHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import kotlin.coroutines.resume

data class EdicionEntidad(
    val resultado: String,
    val original: String,
    /**
     * `pendiente` (esperando la bajada), `escribiendo` (sobre el original; si el proceso muere aquí, al arrancar se
     * restaura), `aplicada`, `sin_permiso`, `descartada`, `cambiado` (el usuario cambió o movió el original),
     * `sin_respaldo` (falta el archivo de respaldo), `fallida` (queda como archivo nuevo) o `danada` (no se pudo
     * escribir ni restaurar: el original verdadero sigue en el respaldo).
     */
    val estado: String = "pendiente",
    val creadaEn: Long = System.currentTimeMillis(),
)

/** Copia del original antes de la primera edición (la de una segunda edición se conserva: es el original verdadero). */
data class RespaldoEntidad(
    /** Id de MediaStore del archivo editado (la forma del URI varía: `external` o `external_primary`). */
    val medioId: Long,
    val uri: String,
    val mime: String,
    val nombre: String,
    val fecha: Long,
    val mediaResultado: String,
    val archivo: String,
    /**
     * sha256 del contenido que dejamos en el archivo (si no coincide, el usuario lo cambió y no se toca); vacío en
     * filas anteriores a la huella (no se comprueba); [Reemplazo.RESTAURANDO] mientras se restaura.
     */
    val huella: String = "",
)

/** Persistencia mínima de ediciones y respaldos (en Botlery es Room; aquí basta un JSON). */
interface EdicionesDao {
    suspend fun edicion(id: String): EdicionEntidad?
    suspend fun pendientes(): List<String>
    suspend fun escribiendo(): List<EdicionEntidad>
    suspend fun guardar(e: EdicionEntidad)
    suspend fun respaldo(id: Long): RespaldoEntidad?
    suspend fun respaldos(): List<RespaldoEntidad>
    suspend fun guardarRespaldo(r: RespaldoEntidad)
    suspend fun borrarRespaldo(id: Long)
}

/** [EdicionesDao] sobre un archivo JSON (escritura atómica por renombrado). */
class DaoArchivo(private val archivo: File) : EdicionesDao {
    private class Datos(val ediciones: MutableMap<String, EdicionEntidad> = mutableMapOf(), val respaldos: MutableMap<Long, RespaldoEntidad> = mutableMapOf())
    private val gson = Gson()
    private val datos: Datos = runCatching {
        gson.fromJson<Datos>(archivo.readText(), object : TypeToken<Datos>() {}.type)
    }.getOrNull() ?: Datos()

    @Synchronized private fun persistir() {
        archivo.parentFile?.mkdirs()
        val part = File(archivo.path + ".part")
        part.writeText(gson.toJson(datos))
        if (!part.renameTo(archivo)) { archivo.delete(); part.renameTo(archivo) }
    }

    override suspend fun edicion(id: String) = synchronized(this) { datos.ediciones[id] }
    override suspend fun pendientes() = synchronized(this) { datos.ediciones.values.filter { it.estado == "pendiente" }.map { it.resultado } }
    override suspend fun escribiendo() = synchronized(this) { datos.ediciones.values.filter { it.estado == "escribiendo" } }
    override suspend fun guardar(e: EdicionEntidad) = synchronized(this) {
        // Solo interesan las que están a medio escribir (para reanudar); las terminadas se olvidan.
        if (e.estado == "escribiendo") datos.ediciones[e.resultado] = e else datos.ediciones.remove(e.resultado)
        persistir()
    }
    override suspend fun respaldo(id: Long) = synchronized(this) { datos.respaldos[id] }
    override suspend fun respaldos() = synchronized(this) { datos.respaldos.values.toList() }
    override suspend fun guardarRespaldo(r: RespaldoEntidad) = synchronized(this) { datos.respaldos[r.medioId] = r; persistir() }
    override suspend fun borrarRespaldo(id: Long) = synchronized(this) { datos.respaldos.remove(id); persistir() }
}

/** Cómo se escribe el resultado sobre el original. */
enum class FormatoSalida { COPIAR, JPEG, PNG, WEBP }

/** La escritura falló y tampoco se pudo restaurar lo que había: el archivo puede estar truncado. */
class Danada(causa: Exception) : Exception(causa)

/** Lógica pura de las ediciones (se prueba en la JVM). */
object ReglasEdicion {
    /** Imagen que se puede reemplazar y recodificar (un GIF perdería la animación). */
    fun esImagenEditable(mime: String): Boolean = mime.startsWith("image/") && normal(mime) != "image/gif"

    fun normal(m: String) = m.lowercase().let { if (it == "image/jpg") "image/jpeg" else it }

    /** Formato con que se escribe el resultado sobre un original [mimeOriginal]; null si no se puede (se deja aparte). */
    fun formato(mimeOriginal: String, mimeResultado: String): FormatoSalida? {
        val o = normal(mimeOriginal)
        if (!esImagenEditable(o)) return null
        if (o == normal(mimeResultado)) return FormatoSalida.COPIAR
        return when (o) {
            "image/jpeg" -> FormatoSalida.JPEG
            "image/png" -> FormatoSalida.PNG
            "image/webp" -> FormatoSalida.WEBP
            else -> null
        }
    }

    /**
     * Escribe [datos] en [salida]. Abrir la salida es lo que falla por permisos (antes de truncar): ese error sube
     * sin tocar nada. Si falla ya truncado, reescribe desde [respaldo] y relanza; si eso también falla, [Danada].
     */
    fun escribirConRespaldo(datos: () -> InputStream, respaldo: () -> InputStream, salida: () -> OutputStream) {
        val o = salida()
        try {
            o.use { s -> datos().use { it.copyTo(s) } }
        } catch (e: Exception) {
            try {
                salida().use { s -> respaldo().use { it.copyTo(s) } }
            } catch (_: Exception) {
                throw Danada(e)
            }
            throw e
        }
    }

    /** sha256 de [i]; con [copia], además lo escribe ahí. */
    fun sha(i: InputStream, copia: File? = null): String {
        val d = MessageDigest.getInstance("SHA-256")
        val b = ByteArray(64 * 1024)
        i.use { e ->
            copia?.parentFile?.mkdirs()
            copia?.outputStream().use { s ->
                while (true) {
                    val n = e.read(b)
                    if (n < 0) break
                    d.update(b, 0, n)
                    s?.write(b, 0, n)
                }
            }
        }
        return d.digest().joinToString("") { "%02x".format(it) }
    }
}


/** Archivo del usuario (en la app, su URI de MediaStore; en pruebas, un archivo). [leer] da null o lanza si ya no existe. */
class Destino(val leer: () -> InputStream?, val escribir: () -> OutputStream)

/**
 * Núcleo del reemplazo sobre la base de ediciones y archivos en [dir] (respaldos y copia previa). [aparte] guarda una
 * copia como archivo nuevo junto al original y devuelve cómo quitarla (null si no se pudo).
 */
class Reemplazo(private val dao: EdicionesDao, private val dir: File) {
    companion object { const val RESTAURANDO = "restaurando" }
    private val tag = "BotleryEdiciones"

    /** Contenido del archivo justo antes de escribir: con él se deshace una escritura fallida o interrumpida. */
    fun antes(medioId: Long) = File(dir, "ediciones/$medioId.antes")
    fun respaldoDe(medioId: Long) = File(dir, "originales/$medioId")
    /** Parámetros de la última edición hecha sobre el respaldo: 1.ª línea la huella del resultado, luego el JSON. */
    fun parametrosDe(medioId: Long) = File(dir, "originales/$medioId.edicion")

    /**
     * Respaldo y parámetros para reabrir la edición sobre el original, solo si siguen vigentes: los parámetros
     * produjeron el contenido actual (misma huella que el respaldo y que el archivo). Si no, null.
     */
    suspend fun guardada(medioId: Long, d: Destino): Pair<File, String>? {
        val r = dao.respaldo(medioId) ?: return null
        val f = File(r.archivo).takeIf { it.isFile } ?: return null
        val p = parametrosDe(medioId).takeIf { it.isFile } ?: return null
        val texto = runCatching { p.readText() }.getOrNull() ?: return null
        val h = texto.substringBefore('\n')
        if (h.isEmpty() || h == RESTAURANDO || h != r.huella || huella(d) != h) return null
        return f to texto.substringAfter('\n')
    }

    private suspend fun guardarParametros(medioId: Long, parametros: String?) {
        val p = parametrosDe(medioId)
        val h = dao.respaldo(medioId)?.huella
        if (parametros == null || h.isNullOrEmpty() || h == RESTAURANDO) { p.delete(); return }
        val part = File(p.path + ".part")
        runCatching {
            part.writeText("$h\n$parametros")
            if (!part.renameTo(p)) { p.delete(); if (!part.renameTo(p)) error("parametros") }
        }.onFailure { p.delete(); part.delete(); Log.w(tag, "parametros no guardados id=$medioId: ${it.javaClass.simpleName}") }
    }

    private fun huella(d: Destino, copia: File? = null): String? =
        runCatching { d.leer()?.let { ReglasEdicion.sha(it, copia) } }
            .onFailure { Log.w(tag, "no se pudo leer el original: ${it.javaClass.simpleName}") }
            .getOrNull()

    /**
     * Escribe [tmp] (resultado completo) sobre [d]; devuelve el estado final, ya guardado en la fila.
     * [desdeOriginal]: [tmp] sale del respaldo (reedición no destructiva), así que no se guarda aparte la versión
     * anterior. [parametros] se conservan solo si describen el resultado respecto al respaldo (primera edición o
     * [desdeOriginal]); en otro caso se borran.
     */
    suspend fun escribir(
        ed: EdicionEntidad, medioId: Long, uri: String, mime: String, nombre: String,
        d: Destino, tmp: File, aparte: (File) -> (() -> Unit)?,
        parametros: String? = null, desdeOriginal: Boolean = false,
    ): String {
        val primera = dao.respaldo(medioId) == null
        val e = intentar(ed, medioId, uri, mime, nombre, d, tmp, aparte, desdeOriginal)
        if (e == "aplicada") guardarParametros(medioId, parametros.takeIf { primera || desdeOriginal })
        dao.guardar(ed.copy(estado = e))
        // Después de guardar el estado: si el proceso muere antes, la reanudación aún tiene con qué restaurar.
        antes(medioId).delete()
        return e
    }

    private suspend fun intentar(
        ed: EdicionEntidad, medioId: Long, uri: String, mime: String, nombre: String,
        d: Destino, tmp: File, aparte: (File) -> (() -> Unit)?, desdeOriginal: Boolean,
    ): String {
        val previo = dao.respaldo(medioId)
        // Se renderizó desde un respaldo que ya no está: sin él no hay original verdadero que conservar.
        if (desdeOriginal && previo == null) return "sin_respaldo"
        // Fila sin archivo: no se respalda el contenido ya editado como si fuera el original (ni se reemplaza).
        if (previo != null && !File(previo.archivo).isFile) return "sin_respaldo"
        val a = antes(medioId)
        val h = huella(d, a) ?: return "descartada" // El original ya no existe.
        if (previo != null && previo.huella.isNotEmpty() && previo.huella != h) return "cambiado"
        val deshacer: suspend () -> Unit
        if (previo == null) {
            val r = respaldoDe(medioId).apply { parentFile?.mkdirs() }
            val part = File(r.path + ".part")
            try {
                a.copyTo(part, overwrite = true)
                if (!part.renameTo(r)) error("respaldo")
                Log.i(tag, "respaldo creado id=$medioId archivo=originales/${r.name}")
            } catch (e: Exception) {
                Log.e(tag, "respaldo fallido id=$medioId archivo=${r.name}: ${e.javaClass.simpleName}")
                return "fallida"
            } finally {
                part.delete()
            }
            dao.guardarRespaldo(RespaldoEntidad(medioId, uri, mime, nombre, System.currentTimeMillis(), ed.resultado, r.path, h))
            deshacer = { dao.borrarRespaldo(medioId); r.delete() }
        } else if (desdeOriginal) {
            // Reedición sobre el original: la versión anterior se rehace desde el respaldo, no hace falta copia.
            deshacer = {}
        } else {
            // Segunda edición: el respaldo sigue siendo el original verdadero; la primera edición queda como archivo.
            val quitar = aparte(a) ?: return "fallida"
            deshacer = { quitar() }
        }
        // Justo antes de escribir: si el usuario cambió o movió el archivo, no se sobrescribe.
        if (huella(d) != h) { deshacer(); return "cambiado" }
        dao.guardar(ed.copy(estado = "escribiendo"))
        try {
            ReglasEdicion.escribirConRespaldo({ tmp.inputStream() }, { a.inputStream() }, d.escribir)
        } catch (e: Danada) {
            Log.e(tag, "escritura y restauración fallaron id=$medioId: ${e.javaClass.simpleName}")
            // Respaldo (y copia aparte) intactos. El archivo está truncado: «Restaurar original» y el arranque lo
            // reponen sin comprobar la huella (la de antes ya no coincide) ni guardar lo truncado como `_editada`.
            dao.respaldo(medioId)?.let { dao.guardarRespaldo(it.copy(huella = RESTAURANDO)) }
            return "danada"
        } catch (e: SecurityException) {
            Log.w(tag, "sin permiso para reemplazar id=$medioId")
            deshacer(); return "sin_permiso"
        } catch (e: Exception) {
            Log.e(tag, "reemplazo falló id=$medioId: ${e.javaClass.simpleName}")
            deshacer(); return "fallida"
        }
        dao.respaldo(medioId)?.let { dao.guardarRespaldo(it.copy(huella = ReglasEdicion.sha(tmp.inputStream()))) }
        return "aplicada"
    }

    /** Fila que quedó en `escribiendo` (el proceso murió a la mitad): vuelve a poner lo que había. */
    suspend fun reanudar(ed: EdicionEntidad, medioId: Long, d: Destino?): String {
        val r = dao.respaldo(medioId)
        val primera = r != null && r.mediaResultado == ed.resultado
        val a = antes(medioId)
        // Sin la copia previa, en la primera edición el respaldo es lo que había.
        val fuente = a.takeIf { it.isFile } ?: r?.let { File(it.archivo) }?.takeIf { primera && it.isFile }
        val restauracion = if (d != null && fuente != null) runCatching {
            d.escribir().use { s -> fuente.inputStream().use { it.copyTo(s) } }
        } else null
        restauracion?.onFailure { Log.e(tag, "reanudar restauración falló id=$medioId: ${it.javaClass.simpleName}") }
        val ok = restauracion?.isSuccess == true
        val e = if (ok) "fallida" else "danada"
        if (ok && primera) {
            dao.borrarRespaldo(medioId)
            parametrosDe(medioId).delete()
            val borrado = File(r!!.archivo).delete()
            Log.i(tag, "respaldo limpiado id=$medioId archivo=${File(r.archivo).name} borrado=$borrado")
        }
        // Truncado sin poder reponer: que la restauración (visor o próximo arranque) no exija la huella.
        if (!ok && r != null) dao.guardarRespaldo(r.copy(huella = RESTAURANDO))
        dao.guardar(ed.copy(estado = e))
        if (ok) a.delete()
        return e
    }

    /**
     * Vuelve a poner el respaldo; antes guarda la versión editada con [aparte]. Deja subir la `SecurityException` de
     * abrir la escritura (el visor pide el permiso y reintenta; con [RESTAURANDO] ya no repite la copia).
     * Devuelve `restaurado`, `sin_respaldo`, `no_existe`, `cambiado`, `sin_copia` o `danada` (el respaldo se conserva).
     */
    suspend fun restaurar(medioId: Long, d: Destino, aparte: (File) -> (() -> Unit)?): String {
        val r = dao.respaldo(medioId) ?: return "sin_respaldo"
        val f = File(r.archivo)
        if (!f.isFile) return "sin_respaldo"
        if (r.huella != RESTAURANDO) {
            val a = antes(medioId)
            try {
                val h = huella(d, a) ?: return "no_existe"
                if (r.huella.isNotEmpty() && h != r.huella) return "cambiado"
                aparte(a) ?: return "sin_copia"
            } finally {
                a.delete()
            }
            dao.guardarRespaldo(r.copy(huella = RESTAURANDO))
        }
        val o = d.escribir()
        val restauracion = runCatching { o.use { s -> f.inputStream().use { it.copyTo(s) } } }
        if (restauracion.isFailure) {
            Log.e(tag, "restauración fallida id=$medioId: ${restauracion.exceptionOrNull()?.javaClass?.simpleName}")
            return "danada"
        }
        dao.borrarRespaldo(medioId)
        parametrosDe(medioId).delete()
        val borrado = f.delete()
        Log.i(tag, "respaldo limpiado id=$medioId archivo=${f.name} borrado=$borrado")
        return "restaurado"
    }

    /** Respaldos cuyo original se borró (fuera de la app): fuera la fila y el archivo. [borrado]: solo si es seguro. */
    suspend fun limpiar(borrado: (String) -> Boolean) {
        for (r in dao.respaldos()) if (borrado(r.uri)) {
            dao.borrarRespaldo(r.medioId)
            parametrosDe(r.medioId).delete()
            val archivo = File(r.archivo)
            val borradoArchivo = archivo.delete()
            Log.i(tag, "respaldo limpiado id=${r.medioId} archivo=${archivo.name} borrado=$borradoArchivo")
        }
    }
}

/**
 * Reemplazo local de un original por su edición, con respaldo para restaurarlo (portado de Botlery sin la parte de
 * ediciones remotas). Requiere API 29+ (escritura sobre MediaStore); en versiones anteriores el editor solo guarda copia.
 */
object Ediciones {
    private const val TAG = "LumaLoopEdiciones"
    // ponytail: un candado para todas las ediciones; uno por original si hiciera falta paralelismo.
    private val candado = Mutex()

    private val ETIQUETAS = arrayOf(
        ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
        ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
    )
    private val ETIQUETAS_GPS = arrayOf(
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
    )

    /** Reemplazar el original (con respaldo) solo es posible con MediaStore de API 29+. */
    fun reemplazoDisponible(uri: Uri): Boolean = Build.VERSION.SDK_INT >= 29 && uri.authority == MediaStore.AUTHORITY

    @Volatile private var dao: DaoArchivo? = null
    private fun dao(c: Context): DaoArchivo = dao ?: synchronized(this) {
        dao ?: DaoArchivo(File(c.applicationContext.filesDir, "ediciones/ediciones.json")).also { dao = it }
    }
    private fun nucleo(app: Context) = Reemplazo(dao(app), app.filesDir)

    /** URI que entrega los bytes sin redactar (GPS incluido) si hay ACCESS_MEDIA_LOCATION; si no, la misma. */
    private fun sinRedactar(app: Context, uri: Uri): Uri =
        if (Build.VERSION.SDK_INT >= 29 &&
            app.checkSelfPermission(android.Manifest.permission.ACCESS_MEDIA_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED &&
            uri.authority == MediaStore.AUTHORITY
        ) runCatching { MediaStore.setRequireOriginal(uri) }.getOrDefault(uri) else uri

    private fun destino(app: Context, uri: Uri) = Destino(
        { runCatching { app.contentResolver.openInputStream(sinRedactar(app, uri)) }.getOrNull() ?: app.contentResolver.openInputStream(uri) },
        { app.contentResolver.openOutputStream(uri, "wt") ?: error("sin flujo") },
    )

    /** Álbum de LumaLoop donde caen las copias (`_editada`, guardar copia). */
    @Volatile var album: String = "LumaLoop"

    /** Guarda una copia como `<nombre>_editada` en el álbum; devuelve cómo quitarla. */
    private fun aparte(app: Context, nombre: String): (File) -> (() -> Unit)? = { f ->
        val base = nombre.substringBeforeLast('.', nombre)
        // copyToPublicAlbum deduce el tipo por la extensión: se copia a un temporal con la del original (no `.antes`).
        val ext = nombre.substringAfterLast('.', "").ifEmpty { "jpg" }
        val tmp = File(File(app.cacheDir, "ediciones").apply { mkdirs() }, "${base}_editada.$ext")
        try {
            f.copyTo(tmp, overwrite = true)
            runBlocking { MediaStoreHelper.copyToPublicAlbum(app, Uri.fromFile(tmp), "${base}_editada", album) }?.let { u ->
                { runCatching { app.contentResolver.delete(u, null, null) }; Unit }
            }
        } catch (e: Exception) {
            Log.w(TAG, "copia _editada fallida: ${e.javaClass.simpleName}")
            null
        } finally {
            tmp.delete()
        }
    }

    private fun esVideo(mime: String) = mime.startsWith("video/")

    private fun ruta(app: Context, uri: Uri): String? = runCatching {
        @Suppress("DEPRECATION")
        app.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()?.takeIf { File(it).isFile }

    /** Que MediaStore relea el archivo (tamaño, medidas, orientación, fecha). */
    private suspend fun refrescar(app: Context, uri: Uri, mime: String) {
        val r = ruta(app, uri)
        if (r != null) {
            withTimeoutOrNull(10_000) {
                suspendCancellableCoroutine<Unit> { c ->
                    MediaScannerConnection.scanFile(app, arrayOf(r), arrayOf(mime)) { _, _ -> if (c.isActive) c.resume(Unit) }
                }
            }
        } else {
            runCatching {
                app.contentResolver.update(uri, ContentValues().apply {
                    put(MediaStore.MediaColumns.DATE_MODIFIED, System.currentTimeMillis() / 1000)
                }, null, null)
            }
        }
    }

    /** Fecha de captura, cámara y GPS del original al resultado (mejor esfuerzo). */
    private fun copiarExif(app: Context, uriO: Uri, mime: String, tmp: File, normalizar: Boolean) = runCatching {
        // Antes de Android 11 solo se escribe EXIF en JPEG.
        if (Build.VERSION.SDK_INT < 30 && ReglasEdicion.normal(mime) != "image/jpeg") return@runCatching
        val o = (runCatching { app.contentResolver.openInputStream(sinRedactar(app, uriO)) }.getOrNull() ?: app.contentResolver.openInputStream(uriO))?.use { ExifInterface(it) } ?: return@runCatching
        val d = ExifInterface(tmp.path)
        ETIQUETAS.forEach { t -> o.getAttribute(t)?.let { d.setAttribute(t, it) } }
        val ll = o.latLong
        if (ll != null && (ll[0] != 0.0 || ll[1] != 0.0)) ETIQUETAS_GPS.forEach { t -> o.getAttribute(t)?.let { d.setAttribute(t, it) } }
        if (normalizar) d.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
        d.saveAttributes()
    }.onFailure { Log.w(TAG, "exif: ${it.javaClass.simpleName}") }

    /** Al arrancar: restaura lo que quedó a medio escribir (el proceso murió durante un reemplazo). */
    suspend fun reanudar(c: Context) = withContext(Dispatchers.IO) {
        val app = c.applicationContext
        val dao = dao(app)
        candado.withLock {
            val n = nucleo(app)
            for (ed in dao.escribiendo()) {
                val uri = Uri.parse(ed.original)
                val id = runCatching { ContentUris.parseId(uri) }.getOrNull()
                val e = if (id == null) "danada" else runCatching { n.reanudar(ed, id, destino(app, uri)) }.getOrDefault("danada")
                Log.i(TAG, "reanudar original=${ed.original} resultado=$e")
            }
        }
    }

    suspend fun tieneRespaldo(c: Context, medioId: Long): Boolean = withContext(Dispatchers.IO) {
        dao(c).respaldo(medioId)?.let { File(it.archivo).isFile } == true
    }

    /**
     * Restaura el original y deja la versión editada como `_editada`. Devuelve el aviso para el usuario. Deja subir
     * la excepción de permisos (el editor la usa para pedirlo y reintentar).
     */
    suspend fun restaurar(c: Context, medioId: Long, uri: Uri, conservarEditada: Boolean = true): String = withContext(Dispatchers.IO) {
        val app = c.applicationContext
        candado.withLock {
            val r = dao(app).respaldo(medioId) ?: return@withLock "No hay respaldo del original"
            app.contentResolver.openFileDescriptor(uri, "rw")?.close()
            val copia = if (conservarEditada) aparte(app, r.nombre) else { _: File -> {} }
            val estado = nucleo(app).restaurar(medioId, destino(app, uri), copia)
            Log.i(TAG, "restaurar id=$medioId resultado=$estado")
            when (estado) {
                "restaurado" -> {
                    refrescar(app, uri, r.mime)
                    if (conservarEditada) "Original restaurado; la versión editada quedó como «_editada»" else "Original restaurado"
                }
                "sin_respaldo" -> "Falta el archivo de respaldo: no se puede restaurar"
                "no_existe" -> "El archivo ya no existe"
                "cambiado" -> "El archivo cambió desde la edición: no se restaura para no perder esos cambios"
                "sin_copia" -> "No se pudo guardar la versión editada: no se restauró nada"
                else -> "No se pudo restaurar el original; sigue a salvo en el respaldo: vuelve a intentarlo"
            }
        }
    }

    /** Respaldo del original y parámetros de la última edición, si siguen vigentes (reedición no destructiva). */
    suspend fun edicionGuardada(c: Context, medioId: Long, uri: Uri): Pair<File, String>? = withContext(Dispatchers.IO) {
        val app = c.applicationContext
        candado.withLock { runCatching { nucleo(app).guardada(medioId, destino(app, uri)) }.getOrNull() }
    }

    fun copiarExifDe(c: Context, uriOrigen: Uri, mime: String, destinoTmp: File, normalizar: Boolean = true) {
        copiarExif(c.applicationContext, uriOrigen, mime, destinoTmp, normalizar)
    }

    /** Escribe [tmp] sobre el original [uri] con respaldo; devuelve el estado (`aplicada`, `sin_permiso`, ...). */
    suspend fun reemplazarLocal(
        c: Context,
        medioId: Long,
        uri: Uri,
        mime: String,
        nombre: String,
        tmp: File,
        parametros: String? = null,
        desdeOriginal: Boolean = false,
    ): String = withContext(Dispatchers.IO) {
        val app = c.applicationContext
        candado.withLock {
            val cr = app.contentResolver
            val toma = runCatching {
                cr.query(uri, arrayOf(MediaStore.MediaColumns.DATE_TAKEN), null, null, null)?.use {
                    if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else 0L
                }
            }.getOrNull() ?: 0L
            // Prueba de escritura sin truncar: si falta permiso, sube antes de crear respaldo.
            cr.openFileDescriptor(uri, "rw")?.close()
            if (!esVideo(mime)) copiarExif(app, uri, mime, tmp, normalizar = true)
            val orig = uri.toString()
            val ed = EdicionEntidad(resultado = "local:$medioId:${System.currentTimeMillis()}", original = orig)
            val estado = nucleo(app).escribir(ed, medioId, orig, mime, nombre, destino(app, uri), tmp, aparte(app, nombre),
                parametros, desdeOriginal,
            )
            Log.i(TAG, "reemplazo local id=$medioId estado=$estado")
            if (estado == "aplicada") {
                refrescar(app, uri, mime)
                if (toma > 0) runCatching {
                    cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.DATE_TAKEN, toma) }, null, null)
                }
            }
            estado
        }
    }
}
