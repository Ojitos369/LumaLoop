package com.ojitos369.lumaloop.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.effect.Crop
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Parámetros inmutables de edición (estilo Galaxy). Recorte en fracciones 0..1
 * sobre la imagen/video YA rotado y espejado (lo que ve el usuario).
 * Orden de transformación (idéntico en vista previa y exportación):
 * espejo horizontal -> rotación (sentido horario) -> recorte.
 */
data class GalaxyEditParams(
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
    val aspectRatioId: String = "Free",
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val muteAudio: Boolean = false,
    val speed: Float = 1f
) {
    val hasCrop: Boolean
        get() = cropLeft > 0.0005f || cropTop > 0.0005f || cropRight < 0.9995f || cropBottom < 0.9995f
}

/** (id, etiqueta) de las relaciones de aspecto disponibles. */
val GalaxyAspectOptions: List<Pair<String, String>> = listOf(
    "Free" to "Libre",
    "Wallpaper" to "Wallpaper",
    "Original" to "Original",
    "9:16" to "9:16",
    "16:9" to "16:9",
    "3:4" to "3:4",
    "4:3" to "4:3",
    "1:1" to "1:1"
)

/**
 * Relación ancho/alto para [id] o null si es "Free".
 * [displayRatio] = relación del medio ya rotado (para "Original").
 */
fun galaxyAspectRatioOf(id: String, screenWidth: Int, screenHeight: Int, displayRatio: Float): Float? =
    when (id) {
        "Wallpaper" -> if (screenHeight > 0) screenWidth.toFloat() / screenHeight else null
        "Original" -> displayRatio
        "9:16" -> 9f / 16f
        "16:9" -> 16f / 9f
        "3:4" -> 3f / 4f
        "4:3" -> 4f / 3f
        "1:1" -> 1f
        else -> null
    }

private fun exifMatrix(orientation: Int): Matrix {
    val m = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
    }
    return m
}

private fun readExifOrientation(context: Context, uri: Uri): Int = try {
    context.contentResolver.openInputStream(uri)?.use {
        ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } ?: ExifInterface.ORIENTATION_NORMAL
} catch (_: Exception) {
    ExifInterface.ORIENTATION_NORMAL
}

/** Decodifica [uri] con lado mayor <= ~[maxSide] y aplica la orientación EXIF. null si falla. */
suspend fun galaxyLoadOrientedBitmap(context: Context, uri: Uri, maxSide: Int): Bitmap? =
    withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val big = maxOf(bounds.outWidth, bounds.outHeight)
            if (big <= 0) return@withContext null
            var sample = 1
            while (big / (sample * 2) >= maxSide) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return@withContext null
            val m = exifMatrix(readExifOrientation(context, uri))
            if (m.isIdentity) raw
            else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also { if (it !== raw) raw.recycle() }
        } catch (_: Throwable) {
            null
        }
    }

/**
 * Exporta la imagen editada a JPEG q95 (lado mayor <= 2400 px) en cacheDir.
 * Orden: EXIF -> espejo -> rotación -> recorte (mín. 16 px) -> escala.
 */
suspend fun exportEditedImage(context: Context, uri: Uri, params: GalaxyEditParams): File =
    withContext(Dispatchers.IO) {
        val src = galaxyLoadOrientedBitmap(context, uri, 4096)
            ?: throw IllegalStateException("No se pudo leer la imagen")
        val m = Matrix()
        if (params.flipHorizontal) m.postScale(-1f, 1f)
        val rot = ((params.rotationDegrees % 360) + 360) % 360
        if (rot != 0) m.postRotate(rot.toFloat())
        val oriented = if (m.isIdentity) src
        else Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)

        val w = oriented.width
        val h = oriented.height
        val l = (params.cropLeft.coerceIn(0f, 1f) * w).toInt().coerceIn(0, w - 1)
        val t = (params.cropTop.coerceIn(0f, 1f) * h).toInt().coerceIn(0, h - 1)
        var r = (params.cropRight.coerceIn(0f, 1f) * w).toInt().coerceIn(l + 1, w)
        var b = (params.cropBottom.coerceIn(0f, 1f) * h).toInt().coerceIn(t + 1, h)
        var left = l
        var top = t
        if (r - left < 16) { left = (r - 16).coerceAtLeast(0); r = (left + 16).coerceAtMost(w) }
        if (b - top < 16) { top = (b - 16).coerceAtLeast(0); b = (top + 16).coerceAtMost(h) }
        var out = Bitmap.createBitmap(oriented, left, top, (r - left).coerceAtLeast(1), (b - top).coerceAtLeast(1))

        val big = maxOf(out.width, out.height)
        if (big > 2400) {
            val s = 2400f / big
            val scaled = Bitmap.createScaledBitmap(
                out, (out.width * s).toInt().coerceAtLeast(1), (out.height * s).toInt().coerceAtLeast(1), true
            )
            if (scaled !== out) out = scaled
        }
        val file = File(context.cacheDir, "galaxy_edit_${System.currentTimeMillis()}.jpg")
        file.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        file
    }

/** Handle de una exportación de video en curso. */
class GalaxyVideoExportJob internal constructor(
    private val transformer: Transformer,
    private val onCancel: () -> Unit
) {
    fun cancel() {
        onCancel()
        transformer.cancel()
    }
}

/**
 * Exporta el video editado a MP4 H.264. LLAMAR EN EL HILO PRINCIPAL.
 * Callbacks siempre en el hilo principal. Cancelable con [GalaxyVideoExportJob.cancel].
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun exportEditedVideo(
    context: Context,
    uri: Uri,
    params: GalaxyEditParams,
    isWatch: Boolean,
    onProgress: (Float) -> Unit,
    onDone: (File) -> Unit,
    onError: (Throwable) -> Unit
): GalaxyVideoExportJob {
    val output = File(context.cacheDir, "galaxy_edit_${System.currentTimeMillis()}.mp4")
    val clip = MediaItem.ClippingConfiguration.Builder().apply {
        if (params.trimStartMs > 0) setStartPositionMs(params.trimStartMs)
        if (params.trimEndMs > params.trimStartMs + 300) setEndPositionMs(params.trimEndMs)
    }.build()
    val item = MediaItem.Builder().setUri(uri).setClippingConfiguration(clip).build()

    val video = mutableListOf<Effect>()
    val rot = ((params.rotationDegrees % 360) + 360) % 360
    if (rot != 0 || params.flipHorizontal) {
        video += ScaleAndRotateTransformation.Builder()
            .setRotationDegrees(-rot.toFloat()) // Media3 rota antihorario
            .setScale(if (params.flipHorizontal) -1f else 1f, 1f)
            .build()
    }
    if (params.hasCrop) {
        video += Crop(
            params.cropLeft * 2f - 1f,   // left
            params.cropRight * 2f - 1f,  // right
            1f - params.cropBottom * 2f, // bottom
            1f - params.cropTop * 2f     // top
        )
    }
    if (isWatch) video += Presentation.createForHeight(480)
    if (params.speed != 1f) video += SpeedChangeEffect(params.speed)

    val removeAudio = isWatch || params.muteAudio
    val audio = mutableListOf<AudioProcessor>()
    if (params.speed != 1f && !removeAudio) {
        audio += SonicAudioProcessor().apply { setSpeed(params.speed) }
    }
    val edited = EditedMediaItem.Builder(item)
        .setRemoveAudio(removeAudio)
        .setEffects(Effects(audio, video))
        .build()

    val reportError = onError
    val handler = Handler(Looper.getMainLooper())
    val holder = ProgressHolder()
    var finished = false
    lateinit var transformer: Transformer
    val poll = object : Runnable {
        override fun run() {
            if (finished) return
            if (transformer.getProgress(holder) != Transformer.PROGRESS_STATE_NOT_STARTED) {
                onProgress((holder.progress / 100f).coerceIn(0f, 1f))
            }
            handler.postDelayed(this, 200)
        }
    }
    transformer = Transformer.Builder(context)
        .setVideoMimeType(MimeTypes.VIDEO_H264)
        .setAudioMimeType(MimeTypes.AUDIO_AAC)
        .addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                finished = true
                handler.removeCallbacks(poll)
                onProgress(1f)
                onDone(output)
            }

            override fun onError(
                composition: Composition,
                exportResult: ExportResult,
                exportException: ExportException
            ) {
                finished = true
                handler.removeCallbacks(poll)
                output.delete()
                reportError.invoke(exportException)
            }
        })
        .build()
    transformer.start(edited, output.absolutePath)
    handler.postDelayed(poll, 200)
    return GalaxyVideoExportJob(transformer) {
        finished = true
        handler.removeCallbacks(poll)
        output.delete()
    }
}

/** Miniaturas del filmstrip (~96 px de alto), repartidas en la duración. */
suspend fun extractVideoThumbnails(
    context: Context,
    uri: Uri,
    durationMs: Long,
    count: Int = 8
): List<ImageBitmap> = withContext(Dispatchers.IO) {
    val result = ArrayList<ImageBitmap>(count)
    val mmr = MediaMetadataRetriever()
    try {
        mmr.setDataSource(context, uri)
        var last: ImageBitmap? = null
        for (i in 0 until count) {
            val tUs = if (durationMs <= 0) 0L else (durationMs * 1000L * (2 * i + 1)) / (2 * count)
            val frame = try {
                mmr.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } catch (_: Exception) {
                null
            }
            val bmp = if (frame != null && frame.height > 0) {
                val h = 96
                val w = (frame.width * h / frame.height.toFloat()).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(frame, w, h, true).asImageBitmap().also { last = it }
            } else last
            if (bmp != null) result += bmp
        }
    } catch (_: Exception) {
    } finally {
        try { mmr.release() } catch (_: Exception) {}
    }
    result
}
