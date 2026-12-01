package com.ojitos369.lumaloop.editor

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns

internal data class AudioSeleccionado(val nombre: String, val duracionMs: Long)

internal fun leerAudioSeleccionado(contexto: Context, uri: Uri): AudioSeleccionado {
    val nombre = contexto.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: "Audio elegido"
    val lector = MediaMetadataRetriever()
    try {
        lector.setDataSource(contexto, uri)
        val duracion = lector.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            ?: error("No se pudo leer la duración del audio")
        check(duracion > 0) { "El audio no tiene duración válida" }
        return AudioSeleccionado(nombre, duracion)
    } finally {
        lector.release()
    }
}
