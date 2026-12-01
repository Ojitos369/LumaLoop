package com.ojitos369.lumaloop.editor

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import android.provider.MediaStore
import com.ojitos369.lumaloop.editor.datos.Ediciones
import com.ojitos369.lumaloop.editor.datos.FormatoSalida
import com.ojitos369.lumaloop.editor.datos.Medio
import com.ojitos369.lumaloop.editor.datos.ReglasEdicion
import com.ojitos369.lumaloop.editor.logica.ColorGalaxy
import com.ojitos369.lumaloop.editor.logica.EdicionGuardada
import com.ojitos369.lumaloop.editor.logica.EdicionImagen
import com.ojitos369.lumaloop.editor.logica.ParametrosEdicion
import com.ojitos369.lumaloop.editor.logica.FiltroGalaxy
import com.ojitos369.lumaloop.editor.logica.MAX_PIXELES_SALIDA
import com.ojitos369.lumaloop.editor.logica.RectEntero
import com.ojitos369.lumaloop.editor.logica.calcularInSampleSize
import com.ojitos369.lumaloop.editor.logica.dimensionesRotadas
import com.ojitos369.lumaloop.editor.logica.escalaEnderezado
import com.ojitos369.lumaloop.editor.logica.esquinasPerspectiva
import com.ojitos369.lumaloop.editor.logica.nombreConSufijoEditado
import com.ojitos369.lumaloop.editor.logica.rectPixelesDeRecorte
import com.ojitos369.lumaloop.editor.logica.tamanoAcotado
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.ojitos369.lumaloop.ui.utils.MediaStoreHelper
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.min

/** Lado mayor de la vista previa: el color (ColorGalaxy, por píxel) se recalcula sobre ella en segundo plano. */
private const val LADO_VISTA_PREVIA = 1080
private const val LADO_MINIATURA_FILTRO = 160

internal data class FormatoExportacion(
    val mime: String,
    val extension: String,
    val formatoCompresion: Bitmap.CompressFormat,
    val requiereFondoBlanco: Boolean,
)

internal fun formatoDeCopia(mimeOriginal: String): FormatoExportacion =
    when (ReglasEdicion.normal(mimeOriginal)) {
        "image/png" -> FormatoExportacion("image/png", "png", Bitmap.CompressFormat.PNG, false)
        "image/webp" -> FormatoExportacion(
            "image/webp",
            "webp",
            if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP,
            false,
        )
        else -> FormatoExportacion("image/jpeg", "jpg", Bitmap.CompressFormat.JPEG, true)
    }

internal fun formatoDeReemplazo(mimeOriginal: String): FormatoExportacion? {
    val f = ReglasEdicion.formato(mimeOriginal, "image/jpeg") ?: return null
    val norm = ReglasEdicion.normal(mimeOriginal)
    return when (f) {
        FormatoSalida.PNG -> FormatoExportacion(norm, "png", Bitmap.CompressFormat.PNG, false)
        FormatoSalida.WEBP -> FormatoExportacion(
            norm,
            "webp",
            if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP,
            false,
        )
        FormatoSalida.JPEG, FormatoSalida.COPIAR -> FormatoExportacion("image/jpeg", "jpg", Bitmap.CompressFormat.JPEG, true)
    }
}

/**
 * Decodifica [medio] (o su respaldo [original]) con BitmapFactory (minSdk 24, sin ImageDecoder), con `inSampleSize`
 * para no pasar de [maxPixeles], reducida a [ladoMax] si se pide, y ya orientada por EXIF.
 */
private fun decodificar(context: Context, medio: Medio, original: File?, maxPixeles: Long, ladoMax: Int = 0): Bitmap? {
    val abrir = { original?.inputStream() ?: context.contentResolver.openInputStream(medio.uri) }
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    abrir()?.use { BitmapFactory.decodeStream(it, null, o) }
    if (o.outWidth <= 0 || o.outHeight <= 0) return null
    var sample = calcularInSampleSize(o.outWidth, o.outHeight, maxPixeles)
    if (ladoMax > 0) while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= ladoMax) sample *= 2
    val bmp = abrir()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
    val orient = runCatching { abrir()?.use { androidx.exifinterface.media.ExifInterface(it).rotationDegrees } }.getOrNull() ?: 0
    val volteo = runCatching { abrir()?.use { androidx.exifinterface.media.ExifInterface(it).isFlipped } }.getOrNull() ?: false
    val m = android.graphics.Matrix()
    if (volteo) m.postScale(-1f, 1f)
    if (orient != 0) m.postRotate(orient.toFloat())
    var r = if (m.isIdentity) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also { if (it !== bmp) bmp.recycle() }
    if (ladoMax > 0 && maxOf(r.width, r.height) > ladoMax) {
        val (w, h) = tamanoAcotado(r.width, r.height, ladoMax)
        if (w > 0 && h > 0) r = Bitmap.createScaledBitmap(r, w, h, true).also { if (it !== r) r.recycle() }
    }
    return r
}

/** Carga una versión reducida de [medio] (o de su [original]) para la vista previa interactiva (ya orientada por EXIF). */
internal suspend fun cargarVistaPrevia(context: Context, medio: Medio, original: File? = null): Bitmap? = withContext(Dispatchers.IO) {
    runCatching { decodificar(context, medio, original, MAX_PIXELES_SALIDA, LADO_VISTA_PREVIA) }.getOrNull()
}

/** Carga el original aplicando `inSampleSize` para no superar ~24 MP al exportar. */
internal suspend fun cargarParaGuardar(context: Context, medio: Medio, original: File? = null): Bitmap? = withContext(Dispatchers.IO) {
    runCatching { decodificar(context, medio, original, MAX_PIXELES_SALIDA) }.getOrNull()
}

/**
 * Renderiza [edicion] sobre [base]. Funciona igual para la vista previa reducida y para el original al guardar,
 * convirtiendo el recorte normalizado (0..1) al tamaño real de [base]. El color (filtro, tono y color puntual) usa
 * [ColorGalaxy] por píxel y las decoraciones se dibujan encima, en coordenadas del recorte (solo con [incluirRecorte]).
 */
internal fun renderizarEdicion(
    base: Bitmap,
    edicion: EdicionImagen,
    incluirRecorte: Boolean = true,
    incluirColor: Boolean = true,
    incluirDecoraciones: Boolean = true,
): Bitmap {
    val t = edicion.transformacion
    val (wRot, hRot) = dimensionesRotadas(base.width, base.height, t.rotacion90)
    val rect = if (incluirRecorte) rectPixelesDeRecorte(t.recorte, wRot, hRot) else RectEntero(0, 0, wRot, hRot)
    var salida = Bitmap.createBitmap(rect.ancho, rect.alto, Bitmap.Config.ARGB_8888)
    val lienzo = Canvas(salida)

    val matriz = Matrix().apply {
        postTranslate(-base.width / 2f, -base.height / 2f)
        if (t.rotacionNormalizada != 0) postRotate(t.rotacionNormalizada * 90f)
        if (t.volteoHorizontal) postScale(-1f, 1f)
        if (abs(t.enderezadoGrados) >= 0.05f) {
            val s = escalaEnderezado(wRot, hRot, t.enderezadoGrados)
            postScale(s, s)
            postRotate(t.enderezadoGrados)
        }
        postTranslate(wRot / 2f, hRot / 2f)
        if (t.tienePerspectiva) postConcat(matrizPerspectiva(wRot, hRot, t.perspectivaH, t.perspectivaV))
        postTranslate(-rect.izq.toFloat(), -rect.arr.toFloat())
    }
    lienzo.drawBitmap(base, matriz, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

    if (incluirColor && edicion.hayColor) {
        val conColor = aplicarColorEdicion(salida, edicion)
        if (conColor !== salida) {
            salida.recycle()
            salida = conColor
        }
    }

    if (incluirDecoraciones && incluirRecorte && edicion.decoraciones.isNotEmpty()) {
        dibujarDecoracionesSobre(salida, edicion)
    }
    return salida
}

/**
 * Aplica filtro, tono y color puntual de [edicion] con [ColorGalaxy]; devuelve un bitmap nuevo
 * o [bmp] mismo si no hay cambios de color. No recicla [bmp].
 */
internal fun aplicarColorEdicion(bmp: Bitmap, edicion: EdicionImagen): Bitmap {
    if (!edicion.hayColor) return bmp
    var out = if (edicion.hayFiltro || !edicion.tono.esIdentidad) {
        ColorGalaxy.aplicar(bmp, edicion.filtro, if (edicion.hayFiltro) edicion.intensidadFiltro else 0f, edicion.tono)
    } else bmp
    val cp = edicion.colorPuntual
    if (cp != null) {
        val puntual = ColorGalaxy.colorPuntual(out, cp.tono, cp.tolerancia)
        if (out !== bmp) out.recycle()
        out = puntual
    }
    return out
}

/** Dibuja las decoraciones sobre [bmp] (mutable); el mosaico toma una copia de la imagen sin decorar como fuente. */
internal fun dibujarDecoracionesSobre(bmp: Bitmap, edicion: EdicionImagen) {
    val usaMosaico = edicion.decoraciones.any { it is TrazoDeco && it.herramienta == HerramientaDibujo.MOSAICO }
    val fuente = if (usaMosaico) bmp.copy(Bitmap.Config.ARGB_8888, false) else null
    try {
        dibujarDecoraciones(Canvas(bmp), edicion.decoraciones, bmp.width, bmp.height, fuente)
    } finally {
        fuente?.recycle()
    }
}

/** Matriz que estira el cuadrilátero de [esquinasPerspectiva] sobre el rectángulo completo [ancho]×[alto]. */
internal fun matrizPerspectiva(ancho: Int, alto: Int, perspectivaH: Float, perspectivaV: Float): Matrix {
    val w = ancho.toFloat()
    val h = alto.toFloat()
    val origen = esquinasPerspectiva(w, h, perspectivaH, perspectivaV)
    val destino = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
    return Matrix().apply { setPolyToPoly(origen, 0, destino, 0, 4) }
}

/**
 * Tamaños de salida ofrecidos en «Tamaño y formato» (fracción del lado). 1 = original (acotado a ~24 MP).
 */
internal val ESCALAS_SALIDA = listOf(1f, 0.75f, 0.5f, 0.25f)

/** Reduce [bmp] a [escala] (0 < escala ≤ 1); devuelve el mismo objeto si no hace falta y recicla el original si escala. */
internal fun escalarSalida(bmp: Bitmap, escala: Float): Bitmap {
    if (escala >= 0.999f || escala <= 0f) return bmp
    val w = (bmp.width * escala).toInt().coerceAtLeast(1)
    val h = (bmp.height * escala).toInt().coerceAtLeast(1)
    val r = Bitmap.createScaledBitmap(bmp, w, h, true)
    if (r !== bmp) bmp.recycle()
    return r
}

/** Genera miniaturas cuadradas de la imagen para la tira de filtros estilo Galaxy. */
internal suspend fun generarMiniaturasFiltros(base: Bitmap): Map<FiltroGalaxy, Bitmap> = withContext(Dispatchers.Default) {
    val lado = min(base.width, base.height).coerceAtLeast(1)
    val cx = (base.width - lado) / 2
    val cy = (base.height - lado) / 2
    val cuadrada = Bitmap.createBitmap(base, cx, cy, lado, lado)
    val reducida = Bitmap.createScaledBitmap(cuadrada, LADO_MINIATURA_FILTRO, LADO_MINIATURA_FILTRO, true)
    if (cuadrada !== base) cuadrada.recycle()

    val resultado = LinkedHashMap<FiltroGalaxy, Bitmap>(FiltroGalaxy.entries.size)
    try {
        for (f in FiltroGalaxy.entries) {
            resultado[f] = if (f == FiltroGalaxy.ORIGINAL) {
                reducida.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                ColorGalaxy.aplicar(reducida, f, 1f, com.ojitos369.lumaloop.editor.logica.TonoGalaxy())
            }
        }
    } finally {
        reducida.recycle()
    }
    resultado
}

private fun codificarATemporal(bmp: Bitmap, formato: FormatoExportacion, destino: File) {
    destino.parentFile?.mkdirs()
    val aEscribir = if (formato.requiereFondoBlanco && bmp.hasAlpha()) {
        Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply {
                drawColor(Color.WHITE)
                drawBitmap(bmp, 0f, 0f, null)
            }
        }
    } else bmp
    try {
        destino.outputStream().use { s ->
            if (!aEscribir.compress(formato.formatoCompresion, 95, s)) error("Fallo al codificar imagen")
        }
    } finally {
        if (aEscribir !== bmp) aEscribir.recycle()
    }
}

/**
 * Renderiza en alta resolución (tope ~24 MP) y guarda una copia nueva en MediaStore en el mismo álbum
 * con sufijo `_editado`, conservando fecha y GPS en EXIF.
 */
internal suspend fun guardarComoCopia(
    context: Context,
    medio: Medio,
    edicion: EdicionImagen,
    escala: Float = 1f,
    /** Respaldo del original si la edición se reabrió sobre él. */
    desde: File? = null,
): Boolean =
    withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val original = cargarParaGuardar(app, medio, desde) ?: return@withContext false
        val render = try {
            withContext(Dispatchers.Default) { escalarSalida(renderizarEdicion(original, edicion), escala) }
        } finally {
            original.recycle()
        }
        val formato = formatoDeCopia(medio.mime)
        val tmp = File(File(app.cacheDir, "ediciones").apply { mkdirs() }, "copia_${UUID.randomUUID()}.${formato.extension}")
        try {
            codificarATemporal(render, formato, tmp)
        } finally {
            render.recycle()
        }

        try {
            Ediciones.copiarExifDe(app, medio.uri, formato.mime, tmp, normalizar = true)
            // Copia al álbum de LumaLoop (la galería solo lista ese álbum); funciona también antes de API 29.
            val nombre = nombreConSufijoEditado(medio.nombre, formato.extension).substringBeforeLast('.')
            MediaStoreHelper.copyToPublicAlbum(app, android.net.Uri.fromFile(tmp), nombre, Ediciones.album) != null
        } finally {
            tmp.delete()
        }
    }

/**
 * Renderiza en alta resolución (tope ~24 MP) y reemplaza el archivo original reutilizando el respaldo de
 * [Ediciones]. Deja subir `SecurityException` antes de tocar nada para que la UI pida el permiso del sistema.
 */
internal suspend fun guardarReemplazando(
    context: Context,
    medio: Medio,
    edicion: EdicionImagen,
    escala: Float = 1f,
    /** Respaldo del original: la edición se renderiza sobre él (reedición no destructiva). */
    desde: File? = null,
): String =
    withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val formato = formatoDeReemplazo(medio.mime) ?: return@withContext "formato_no_soportado"
        val (ancho, alto) = desde?.let { f ->
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, o)
            o.outWidth to o.outHeight
        } ?: (medio.ancho to medio.alto).takeIf { it.first > 0 && it.second > 0 } ?: run {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            app.contentResolver.openInputStream(medio.uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            o.outWidth to o.outHeight
        }
        // Reemplazar no debe bajar la resolución del original sin avisar: si habría que reducirla, solo como copia.
        if (calcularInSampleSize(ancho, alto) > 1) return@withContext "muy_grande"
        // Verifica permiso de escritura antes de decodificar/renderizar en alta resolución.
        app.contentResolver.openFileDescriptor(medio.uri, "rw")?.close()
        val original = cargarParaGuardar(app, medio, desde) ?: return@withContext "fallida"
        val render = try {
            withContext(Dispatchers.Default) { escalarSalida(renderizarEdicion(original, edicion), escala) }
        } finally {
            original.recycle()
        }
        val tmp = File(File(app.cacheDir, "ediciones").apply { mkdirs() }, "reemplazo_${medio.id}.${formato.extension}")
        try {
            codificarATemporal(render, formato, tmp)
        } finally {
            render.recycle()
        }
        try {
            val parametros = ParametrosEdicion.codificar(EdicionGuardada(edicion, escala))
            Ediciones.reemplazarLocal(app, medio.id, medio.uri, formato.mime, medio.nombre, tmp, parametros, desdeOriginal = desde != null)
        } finally {
            tmp.delete()
        }
    }
