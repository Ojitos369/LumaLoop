package com.ojitos369.lumaloop.editor

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable

/**
 * Miniaturas de la tira del editor. Un solo `MediaMetadataRetriever` abierto (no es seguro entre hilos: se usa bajo
 * un candado), extracción en `Dispatchers.IO` y caché LRU limitada por bytes. Cada miniatura en pantalla pide la suya
 * desde su propia corrutina: si sale de pantalla antes de su turno, su espera en el candado se cancela y no se extrae.
 */
class MiniaturasEditorVideo(
    private val contexto: Context,
    private val uri: Uri,
    maxBytes: Int = 24 * 1024 * 1024,
) : Closeable {
    private val cache = object : LruCache<String, Bitmap>(maxBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    private val candado = Mutex()
    private var lector: MediaMetadataRetriever? = null
    @Volatile private var cerrado = false

    private fun clave(ms: Long, exacto: Boolean) = "$ms:${if (exacto) 1 else 0}"

    /** Lo que ya está en caché (la exacta o, si no, la aproximada del mismo instante). */
    fun enCache(ms: Long, exacto: Boolean): Bitmap? =
        cache.get(clave(ms, exacto)) ?: if (exacto) null else cache.get(clave(ms, true))

    /** Cuadro en [ms] escalado a [altoPx] de alto. [exacto] decodifica el cuadro preciso (más lento). */
    suspend fun obtener(ms: Long, exacto: Boolean, altoPx: Int): Bitmap? {
        enCache(ms, exacto)?.let { return it }
        return candado.withLock {
            enCache(ms, exacto)?.let { return@withLock it }
            withContext(Dispatchers.IO) {
                ensureActive()
                if (cerrado) return@withContext null
                runCatching {
                    val r = lector ?: MediaMetadataRetriever().also { it.setDataSource(contexto, uri); lector = it }
                    val modo = if (exacto) MediaMetadataRetriever.OPTION_CLOSEST else MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                    val lado = altoPx.coerceAtLeast(16)
                    // Escala manteniendo la proporción dentro de (2·alto × alto): cubre verticales y horizontales.
                    if (android.os.Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(ms * 1000, modo, lado * 2, lado)
                    else r.getFrameAtTime(ms * 1000, modo)?.let { b ->
                        val k = minOf(lado * 2f / b.width, lado.toFloat() / b.height)
                        if (k >= 1f) b else Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true).also { if (it !== b) b.recycle() }
                    }
                }.getOrNull()
            }?.also { cache.put(clave(ms, exacto), it) }
        }
    }

    override fun close() {
        cerrado = true
        cache.evictAll()
        // Se libera dentro del candado para no cerrar el lector a media extracción.
        Thread {
            kotlinx.coroutines.runBlocking { candado.withLock { runCatching { lector?.release() }; lector = null } }
        }.start()
    }

    companion object {
        /** Tasa de cuadros de la pista de video (KEY_FRAME_RATE puede venir como entero o flotante); null si falta. */
        fun leerFps(c: Context, uri: Uri): Float? {
            val ex = MediaExtractor()
            return try {
                ex.setDataSource(c, uri, null)
                (0 until ex.trackCount).map { ex.getTrackFormat(it) }
                    .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                    ?.takeIf { it.containsKey(MediaFormat.KEY_FRAME_RATE) }
                    ?.let { f ->
                        runCatching { f.getFloat(MediaFormat.KEY_FRAME_RATE) }.getOrNull()
                            ?: runCatching { f.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() }.getOrNull()
                    }
            } catch (_: Exception) {
                null
            } finally {
                runCatching { ex.release() }
            }
        }
    }
}
