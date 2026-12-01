package com.ojitos369.lumaloop.editor.datos

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore

/** Medio que recibe el editor (equivale al `Medio` de Botlery, armado desde un elemento de la galería de LumaLoop). */
data class Medio(
    val id: Long,
    val uri: Uri,
    val nombre: String,
    val mime: String,
    val duracionMs: Long = 0,
    val ancho: Int = 0,
    val alto: Int = 0,
    val orientacion: Int = 0,
    val rutaRelativa: String = "",
) {
    companion object {
        /** Lee de MediaStore lo que el editor necesita; el id cae al hash de la URI si no es de MediaStore. */
        fun de(c: Context, uri: Uri, esVideo: Boolean, nombre: String, ancho: Int = 0, alto: Int = 0, orientacion: Int = 0): Medio {
            val id = runCatching { ContentUris.parseId(uri) }.getOrNull()?.takeIf { it >= 0 } ?: (uri.toString().hashCode().toLong() and 0x7fffffffL)
            val mime = runCatching { c.contentResolver.getType(uri) }.getOrNull() ?: if (esVideo) "video/mp4" else "image/jpeg"
            var dur = 0L
            var n = nombre
            var ruta = ""
            if (uri.authority == MediaStore.AUTHORITY) runCatching {
                val cols = mutableListOf(MediaStore.MediaColumns.DISPLAY_NAME)
                if (esVideo) cols += MediaStore.Video.VideoColumns.DURATION
                if (android.os.Build.VERSION.SDK_INT >= 29) cols += MediaStore.MediaColumns.RELATIVE_PATH
                c.contentResolver.query(uri, cols.toTypedArray(), null, null, null)?.use { k ->
                    if (k.moveToFirst()) {
                        k.getString(0)?.let { n = it }
                        if (esVideo) dur = k.getLong(1)
                        if (android.os.Build.VERSION.SDK_INT >= 29) ruta = k.getString(cols.size - 1).orEmpty()
                    }
                }
            }
            return Medio(id, uri, n, mime, dur, ancho, alto, orientacion, ruta)
        }
    }
}
