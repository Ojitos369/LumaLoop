package com.ojitos369.lumaloop.editor

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import android.graphics.Matrix
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Crop
import androidx.media3.effect.GlMatrixTransformation
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.ojitos369.lumaloop.editor.datos.Medio
import com.ojitos369.lumaloop.editor.logica.ColorGalaxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Exporta una [EdicionVideo] a un MP4 nuevo con Media3 Transformer. El original no se toca. */
@OptIn(UnstableApi::class)
object ExportarEditorVideo {

    /** Velocidad constante para todo el tramo. */
    private class VelocidadFija(private val v: Float) : SpeedProvider {
        override fun getSpeed(timeUs: Long): Float = v
        override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
    }

    internal fun editado(fuente: String, e: EdicionVideo, tamVideo: Pair<Int, Int>?): EditedMediaItem {
        val item = MediaItem.Builder()
            .setUri(fuente)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(e.inicioMs)
                    .setEndPositionMs(e.finMs)
                    .build(),
            )
            .build()
        val grados = CalculoEditorVideo.gradosAntihorario(e.rotacion)
        val efectos = mutableListOf<androidx.media3.common.Effect>()
        efectos += ColorGalaxy.efectosVideo(e.filtro, e.intensidadFiltro, e.tono) // antes de Crop/Presentation para no depender del tamaño
        if (grados != 0f) efectos += ScaleAndRotateTransformation.Builder().setRotationDegrees(grados).build()
        enderezadoYVolteo(e, tamVideo)?.let { efectos += it } // sobre el cuadro girado; conserva su tamaño
        perspectiva(e)?.let { efectos += it }
        recorte(e, tamVideo)?.let { efectos += it } // después de rotar: el recorte es sobre el cuadro ya girado
        e.ladoCortoSalida?.let { lado ->
            val (w, h) = if (tamVideo != null) RecorteVideo.dimensionesSalida(e, tamVideo.first, tamVideo.second) else 0 to 0
            // Media3 1.5 no tiene createForShortSide: con el tamaño conocido se fija ancho y alto; si no, el alto.
            if (w <= 0 || h <= 0) efectos += Presentation.createForHeight(lado)
            else if (lado < minOf(w, h)) {
                val (sw, sh) = CalculoEditorVideo.dimensionesConLado(w, h, lado)
                efectos += Presentation.createForWidthAndHeight(sw, sh, Presentation.LAYOUT_SCALE_TO_FIT)
            }
        }
        overlayDecoraciones(e, tamVideo)?.let { efectos += it } // después del recorte, rotación y escala de salida
        val quitarAudio = e.silenciar || e.modoAudio != ModoAudioVideo.ORIGINAL
        val audio = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
        if (!quitarAudio && e.volumen != 100) audio += volumen(e.volumen / 100f)
        // Media3 1.5 no tiene EditedMediaItem.setSpeed: la velocidad va como efecto de video y procesador de audio.
        if (e.velocidad != 1f) {
            efectos.add(0, androidx.media3.effect.SpeedChangeEffect(VelocidadFija(e.velocidad)))
            if (!quitarAudio) audio += androidx.media3.common.audio.SpeedChangingAudioProcessor(VelocidadFija(e.velocidad))
        }
        return EditedMediaItem.Builder(item)
            .setRemoveAudio(quitarAudio)
            .setEffects(Effects(audio, efectos))
            .build()
    }

    /**
     * Enderezado (rotación libre con escala sin bordes) y volteo horizontal como una sola matriz en NDC que conserva el
     * tamaño del cuadro. Necesita el tamaño para no deformar al rotar; sin él solo se aplica el volteo.
     */
    private fun enderezadoYVolteo(e: EdicionVideo, tamVideo: Pair<Int, Int>?): MatrixTransformation? {
        if (e.enderezado == 0f && !e.volteado) return null
        val (w, h) = tamVideo?.takeIf { it.first > 0 && it.second > 0 }
            ?.let { RecorteVideo.tamRotado(it.first, it.second, e.rotacion) } ?: (1 to 1)
        val grados = if (tamVideo == null) 0f else e.enderezado
        val valores = EnderezadoVideo.matrizNdc(grados, e.volteado, w.toFloat(), h.toFloat())
        val matriz = Matrix().apply { setValues(valores) }
        return MatrixTransformation { matriz }
    }

    /** Homografía proyectiva 4×4 en NDC equivalente a `esquinasPerspectiva` sobre el cuadro orientado. */
    private fun perspectiva(e: EdicionVideo): GlMatrixTransformation? {
        if (!PerspectivaVideo.activa(e.perspectivaH, e.perspectivaV)) return null
        val matriz = PerspectivaVideo.matrizGl(e.perspectivaH, e.perspectivaV)
        return GlMatrixTransformation { matriz }
    }

    /** Ganancia constante para mono a 8 canales (una matriz por número de canales de entrada). */
    private fun volumen(ganancia: Float): ChannelMixingAudioProcessor = ChannelMixingAudioProcessor().apply {
        for (n in 1..8) putChannelMixingMatrix(ChannelMixingMatrix.create(n, n).scaleBy(ganancia))
    }

    /**
     * Recorte espacial como [Crop] (NDC: arriba = 1). Con [tamVideo] (ancho x alto sin la rotación de la edición) los
     * bordes caen en píxeles exactos y lados pares; sin él se usa el recorte normalizado tal cual.
     */
    private fun recorte(e: EdicionVideo, tamVideo: Pair<Int, Int>?): Crop? {
        if (e.recorte.esCompleto) return null
        val n = if (tamVideo != null && tamVideo.first > 0 && tamVideo.second > 0) {
            val (w, h) = RecorteVideo.tamRotado(tamVideo.first, tamVideo.second, e.rotacion)
            RecorteVideo.ndc(RecorteVideo.pixeles(e.recorte, w, h), w, h)
        } else RecorteVideo.ndc(e.recorte)
        return Crop(n[0], n[1], n[2], n[3])
    }

    /** Superposición estática con [bitmapDecoraciones] al tamaño exacto de salida (el mosaico no aplica en video). */
    private fun overlayDecoraciones(e: EdicionVideo, tamVideo: Pair<Int, Int>?): OverlayEffect? {
        val visibles = e.decoraciones.filterNot { it is TrazoDeco && it.herramienta == HerramientaDibujo.MOSAICO }
        if (visibles.isEmpty()) return null
        val (wBase, hBase) = if (tamVideo != null && tamVideo.first > 0 && tamVideo.second > 0) {
            RecorteVideo.dimensionesSalida(e, tamVideo.first, tamVideo.second)
        } else {
            1080 to 1080
        }
        val (wSalida, hSalida) = if (tamVideo != null && tamVideo.first > 0 && tamVideo.second > 0) {
            CalculoEditorVideo.dimensionesConLado(wBase, hBase, e.ladoCortoSalida)
        } else {
            e.ladoCortoSalida?.let { it to it } ?: (wBase to hBase)
        }
        val bmp = bitmapDecoraciones(visibles, wSalida, hSalida)
        return OverlayEffect(listOf(BitmapOverlay.createStaticBitmapOverlay(bmp)))
    }

    /**
     * Exporta y guarda como copia en MediaStore (mismo álbum, sufijo `_editado`). Debe llamarse desde el hilo
     * principal (Transformer exige un hilo con Looper y avisa en él). Cancelar la corrutina cancela la exportación.
     * [alProgreso] recibe 0..1. [fuente]: de dónde se lee (el respaldo del original al reabrir una edición).
     * Devuelve el Uri nuevo; lanza si falla.
     */
    suspend fun exportar(
        c: Context,
        m: Medio,
        e: EdicionVideo,
        tamVideo: Pair<Int, Int>? = null,
        fuente: Uri = m.uri,
        alProgreso: (Float) -> Unit,
    ): Uri {
        val temporal = File(c.cacheDir, "editor_video_${System.nanoTime()}.mp4")
        try {
            exportarA(c, fuente, e, tamVideo, temporal, alProgreso)
            return withContext(Dispatchers.IO) { guardarCopia(c, m, temporal) }
        } finally {
            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { temporal.delete() }
        }
    }

    /**
     * Exporta a [destino] (archivo propio: Transformer no escribe sobre lo que lee). Mismas reglas de hilo que
     * [exportar]; si falla o se cancela, [destino] puede quedar a medias y lo borra quien lo pidió.
     */
    suspend fun exportarA(
        c: Context,
        fuente: Uri,
        e: EdicionVideo,
        tamVideo: Pair<Int, Int>?,
        destino: File,
        alProgreso: (Float) -> Unit,
    ) {
        coroutineScope {
            val transformer = Transformer.Builder(c)
                // Sin esto Media3 codifica un cuadro vertical en apaisado con rotación de 90° en metadatos: MediaStore
                // y apps que leen ancho/alto sin `orientation` lo ven ancho y «sin recortar».
                .setPortraitEncodingEnabled(true)
                .apply { if (e.codec != CodecVideo.H264) setVideoMimeType(e.codec.mime) }
                .build()
            val sondeo = launch {
                val h = ProgressHolder()
                while (isActive) {
                    if (transformer.getProgress(h) == Transformer.PROGRESS_STATE_AVAILABLE) alProgreso(h.progress / 100f)
                    delay(200)
                }
            }
            try {
                suspendCancellableCoroutine { cont ->
                    transformer.addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (cont.isActive) cont.resume(Unit)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException,
                        ) {
                            if (cont.isActive) cont.resumeWithException(exportException)
                        }
                    })
                    cont.invokeOnCancellation {
                        if (Looper.myLooper() == Looper.getMainLooper()) transformer.cancel()
                        else Handler(Looper.getMainLooper()).post { transformer.cancel() }
                    }
                    val video = editado(fuente.toString(), e, tamVideo)
                    require(e.modoAudio != ModoAudioVideo.REEMPLAZO || !e.audioReemplazoUri.isNullOrBlank()) {
                        "Elige un audio para reemplazar el original"
                    }
                    val composition = if (e.modoAudio == ModoAudioVideo.REEMPLAZO) {
                        val duracionSalida = e.duracionSalidaMs.coerceAtLeast(1L)
                        val audioDuracion = runCatching {
                            val mmr = android.media.MediaMetadataRetriever()
                            try {
                                mmr.setDataSource(c, Uri.parse(e.audioReemplazoUri))
                                mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                            } finally { mmr.release() }
                        }.getOrElse { throw IllegalArgumentException("No se pudo decodificar el audio elegido", it) }
                        require(audioDuracion > 0) { "El audio elegido no se puede decodificar" }
                        val (inicioAudio, finAudio) = CalculoEditorVideo.recorteAudio(duracionSalida, audioDuracion)
                        require(finAudio > inicioAudio) { "El audio elegido está vacío" }
                        val audioItem = EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.parse(e.audioReemplazoUri))
                            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(inicioAudio).setEndPositionMs(finAudio).build()).build())
                            .setRemoveVideo(true).build()
                        // ponytail: Media3 1.5 no tiene huecos (addGap); si el audio es más corto que el video, se repite
                        // en bucle hasta el final en vez de quedar en silencio. Subir Media3 si hace falta el silencio.
                        val audioSequence = EditedMediaItemSequence(listOf(audioItem), duracionSalida > finAudio - inicioAudio)
                        Composition.Builder(EditedMediaItemSequence(listOf(video)), audioSequence).build()
                    } else {
                        Composition.Builder(EditedMediaItemSequence(listOf(video))).build()
                    }
                    transformer.start(composition, destino.path)
                }
            } finally {
                sondeo.cancel()
            }
        }
        alProgreso(1f)
    }

    /** Copia al álbum de LumaLoop (la galería solo lista ese álbum); funciona también antes de API 29. */
    private fun guardarCopia(c: Context, m: Medio, archivo: File): Uri =
        kotlinx.coroutines.runBlocking {
            com.ojitos369.lumaloop.ui.utils.MediaStoreHelper.copyToPublicAlbum(
                c, Uri.fromFile(archivo), CalculoEditorVideo.nombreEditado(m.nombre).substringBeforeLast('.'),
                com.ojitos369.lumaloop.editor.datos.Ediciones.album,
            )
        } ?: error("MediaStore no creó el archivo")
}
