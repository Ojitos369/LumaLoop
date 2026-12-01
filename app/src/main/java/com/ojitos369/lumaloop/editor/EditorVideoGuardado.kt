package com.ojitos369.lumaloop.editor

import com.ojitos369.lumaloop.editor.logica.EdicionGuardada
import com.ojitos369.lumaloop.editor.logica.EdicionImagen
import com.ojitos369.lumaloop.editor.logica.ParametrosEdicion
import com.ojitos369.lumaloop.editor.logica.ProporcionRecorte
import com.ojitos369.lumaloop.editor.logica.RecorteNormalizado
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Edición de video guardada sobre el original, con el tamaño del cuadro del original (sin rotar) para no recentrar el recorte. */
data class VideoGuardado(val edicion: EdicionVideo, val ancho: Int, val alto: Int)

/**
 * Parámetros de una edición de video en JSON, para reabrir el video editado sobre su original. El color y las
 * decoraciones van como JSON de imagen ([ParametrosEdicion]) anidado. [decodificar] devuelve null si el texto no es
 * de video o es de otra versión: entonces se edita el archivo actual.
 */
object ParametrosVideo {
    private const val VERSION = 1

    /** null si la edición no se puede rehacer más tarde (audio de reemplazo: su permiso de lectura no dura). */
    fun codificar(g: VideoGuardado): String? {
        val e = g.edicion
        if (e.modoAudioEfectivo == ModoAudioVideo.REEMPLAZO) return null
        return buildJsonObject {
            put("k", "video")
            put("v", VERSION)
            put("w", g.ancho)
            put("h", g.alto)
            put("dur", e.duracionMs)
            put("ini", e.inicioMs)
            put("fin", e.finMs)
            put("vel", e.velocidad)
            put("silenciar", e.silenciar)
            put("audio", e.modoAudio.name)
            put("rot", e.rotacion)
            putJsonArray("recorte") { add(e.recorte.izq); add(e.recorte.arr); add(e.recorte.der); add(e.recorte.aba) }
            put("proporcion", e.proporcion.name)
            put("vertical", e.vertical)
            put("propOriginal", e.proporcionOriginal)
            put("volteo", e.volteado)
            put("enderezado", e.enderezado)
            put("ph", e.perspectivaH)
            put("pv", e.perspectivaV)
            put("volumen", e.volumen)
            e.ladoCortoSalida?.let { put("lado", it) }
            put("codec", e.codec.name)
            put("color", ParametrosEdicion.codificar(EdicionGuardada(EdicionImagen(
                filtro = e.filtro, intensidadFiltro = e.intensidadFiltro, tono = e.tono, decoraciones = e.decoraciones,
            ))))
        }.toString()
    }

    fun decodificar(texto: String): VideoGuardado? = runCatching {
        val o = Json.parseToJsonElement(texto).jsonObject
        if (o.str("k") != "video" || o.int("v") != VERSION) return null
        val color = ParametrosEdicion.decodificar(o.str("color"))?.edicion ?: return null
        val r = o.getValue("recorte").jsonArray.map { it.jsonPrimitive.float }
        VideoGuardado(
            EdicionVideo(
                duracionMs = o.long("dur"),
                inicioMs = o.long("ini"),
                finMs = o.long("fin"),
                velocidad = o.float("vel"),
                silenciar = o.bool("silenciar"),
                rotacion = o.int("rot"),
                modoAudio = ModoAudioVideo.valueOf(o.str("audio")),
                recorte = RecorteNormalizado(r[0], r[1], r[2], r[3]),
                proporcion = ProporcionRecorte.valueOf(o.str("proporcion")),
                vertical = o.bool("vertical"),
                proporcionOriginal = o.bool("propOriginal"),
                volteado = o.bool("volteo"),
                enderezado = o.float("enderezado"),
                perspectivaH = o.float("ph"),
                perspectivaV = o.float("pv"),
                volumen = o.int("volumen"),
                ladoCortoSalida = o["lado"]?.jsonPrimitive?.int,
                codec = CodecVideo.valueOf(o.str("codec")),
                filtro = color.filtro,
                intensidadFiltro = color.intensidadFiltro,
                tono = color.tono,
                decoraciones = color.decoraciones,
            ),
            o.int("w"),
            o.int("h"),
        )
    }.getOrNull()

    private fun JsonObject.str(k: String) = getValue(k).jsonPrimitive.content
    private fun JsonObject.int(k: String) = getValue(k).jsonPrimitive.int
    private fun JsonObject.long(k: String) = getValue(k).jsonPrimitive.long
    private fun JsonObject.float(k: String) = getValue(k).jsonPrimitive.float
    private fun JsonObject.bool(k: String) = getValue(k).jsonPrimitive.boolean
}
