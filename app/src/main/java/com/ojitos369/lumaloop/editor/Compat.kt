package com.ojitos369.lumaloop.editor

import android.content.Context
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.memory.MemoryCache
import com.ojitos369.lumaloop.editor.datos.Medio

/** Colores de Botlery que usa el editor. */
object Paleta {
    val AcentoOscuro = Color(0xFF8AB0FF)
    val VisorTexto = Color(0xFFFFFFFF)
    val Velo = Color(0x99000000)
}

object Iconos {
    val Deshacer: ImageVector = ImageVector.Builder("Deshacer", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(
            pathData = PathParser().parsePathString("M12.5 8c-2.65 0-5.05.99-6.9 2.6L2 7v9h9l-3.62-3.62c1.39-1.16 3.16-1.88 5.12-1.88 3.54 0 6.55 2.31 7.6 5.5l2.37-.78C21.08 11.03 17.15 8 12.5 8z").toNodes(),
            pathFillType = PathFillType.NonZero,
            fill = SolidColor(Color.Black),
        )
    }.build()
}

object AccionesMedio {
    fun carpetaImagenJunto(m: Medio): String =
        m.rutaRelativa.takeIf { it.startsWith("DCIM/") || it.startsWith("Pictures/") } ?: "Pictures/"
}

/** Claves de caché de un medio: la URI (`<uri>` o `<uri>@<lado>`) o la miniatura `m:<id>:...`. */
fun esClaveDeMedio(clave: String, id: Long, uri: String): Boolean =
    clave == uri || clave.startsWith("$uri@") || clave.startsWith("m:$id:")

/** Tras reemplazar o restaurar un medio: fuera lo suyo de la caché de Coil para que galería y visor relean el archivo. */
fun olvidarCacheMedio(ctx: Context, id: Long, uri: Uri) {
    val u = uri.toString()
    val loader = ctx.imageLoader
    loader.memoryCache?.let { m -> m.keys.filter { esClaveDeMedio(it.key, id, u) }.forEach { m.remove(it) } }
    loader.diskCache?.remove(u)
    loader.memoryCache?.remove(MemoryCache.Key(u))
}
