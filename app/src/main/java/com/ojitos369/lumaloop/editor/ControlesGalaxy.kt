package com.ojitos369.lumaloop.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Componentes visuales del editor estilo Galería de Samsung Galaxy (One UI), compartidos por los
 * editores de foto y de video. Fondo negro, tarjetas gris oscuro con radio 20 dp y acento amarillo.
 */
object ColoresGalaxy {
    val Amarillo = Color(0xFFFFC107)
    val Fondo = Color.Black
    val Tarjeta = Color(0xFF1E1E1E)
    val BotonInactivo = Color(0xFF2C2C2E)
    val Texto = Color.White
    val TextoApagado = Color.White.copy(alpha = 0.38f)
    val RadioTarjeta: Dp = 20.dp
}

/** Iconos de trazo fino (24×24) al estilo One UI para los editores. */
object IconosGalaxy {
    private fun lineal(nombre: String, trazo: String, grosor: Float = 1.6f): ImageVector =
        ImageVector.Builder(nombre, 24.dp, 24.dp, 24f, 24f).apply {
            addPath(
                pathData = PathParser().parsePathString(trazo).toNodes(),
                pathFillType = PathFillType.NonZero,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = grosor,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()

    private fun relleno(nombre: String, trazo: String): ImageVector =
        ImageVector.Builder(nombre, 24.dp, 24.dp, 24f, 24f).apply {
            addPath(
                pathData = PathParser().parsePathString(trazo).toNodes(),
                pathFillType = PathFillType.NonZero,
                fill = SolidColor(Color.Black),
            )
        }.build()

    private const val CIRCULO_9 = "M12 3a9 9 0 1 1 0 18a9 9 0 1 1 0-18z"

    // Barra superior.
    val Deshacer = lineal("Deshacer", "M9 6L4.5 10.5 9 15 M5 10.5h9.5a5 5 0 0 1 0 10H11")
    val Rehacer = lineal("Rehacer", "M15 6l4.5 4.5L15 15 M19 10.5H9.5a5 5 0 0 0 0 10H13")
    val Mas = relleno(
        "Mas",
        "M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z",
    )

    // Pestañas.
    val Transformar = lineal("Transformar", "M7 3v12a2 2 0 0 0 2 2h12 M3 7h12a2 2 0 0 1 2 2v12 M14 2.5l1.5 1.5L14 5.5 M4 14.5a7 7 0 0 0 4.5 5.5")
    val Filtros = lineal("Filtros", "M12 4a4.5 4.5 0 1 1 0 9a4.5 4.5 0 1 1 0-9z M8.5 10.5a4.5 4.5 0 1 1 0 9a4.5 4.5 0 1 1 0-9z M15.5 10.5a4.5 4.5 0 1 1 0 9a4.5 4.5 0 1 1 0-9z")
    val Tono = lineal("Tono", "$CIRCULO_9 M12 3v3 M12 12l3.5-3.5 M3 12h2.5 M18.5 12H21")
    val Decoraciones = lineal("Decoraciones", "M20.5 12A8.5 8.5 0 1 0 12 20.5 M9 9.5v.6 M15 9.5v.6 M8.5 14c1 1.4 2.2 2 3.5 2 M15 20.5l5.5-5.5 1.5 1.5-5.5 5.5H15z")
    val Herramientas = lineal("Herramientas", "M7.5 4a3.5 3.5 0 1 1 0 7a3.5 3.5 0 1 1 0-7z M16.5 4a3.5 3.5 0 1 1 0 7a3.5 3.5 0 1 1 0-7z M7.5 13a3.5 3.5 0 1 1 0 7a3.5 3.5 0 1 1 0-7z M16.5 13a3.5 3.5 0 1 1 0 7a3.5 3.5 0 1 1 0-7z")

    // Transformar.
    val Voltear = lineal("Voltear", "M12 3v18 M9 7.5L4.5 12 9 16.5z M15 7.5l4.5 4.5-4.5 4.5z")
    val Rotar = lineal("Rotar", "M4.5 10.5h9v9h-9z M10 4.5h2.5a6 6 0 0 1 6 6v2 M16.5 10.5l2 2 2-2")
    val Proporcion = lineal("Proporcion", "M3.5 6h17v12h-17z M7 9h3 M7 9v2.5 M17 15h-3 M17 15v-2.5")
    val AjustarAngulo = lineal("AjustarAngulo", "M5 8.5l12.5-3 2 10-12.5 3z M3 21h18")
    val Enderezar = lineal("Enderezar", "M7 7h10v10H7z M3.5 12a8.5 8.5 0 0 1 3-6.5 M20.5 12a8.5 8.5 0 0 1-3 6.5")
    val PerspectivaH = lineal("PerspectivaH", "M6 4.5l12 3v9l-12 3z")
    val PerspectivaV = lineal("PerspectivaV", "M7.5 6h9l3 12h-15z")
    val Vertical = lineal("Vertical", "M8 3h8a1.5 1.5 0 0 1 1.5 1.5v15A1.5 1.5 0 0 1 16 21H8a1.5 1.5 0 0 1-1.5-1.5v-15A1.5 1.5 0 0 1 8 3z")
    val Horizontal = lineal("Horizontal", "M3 8a1.5 1.5 0 0 1 1.5-1.5h15A1.5 1.5 0 0 1 21 8v8a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 16z")

    // Tono.
    val BalanceLuz = lineal("BalanceLuz", "M9.5 18h5 M10.5 21h3 M12 3a6 6 0 0 0-3.5 10.9V15.5h7v-1.6A6 6 0 0 0 12 3z")
    val Brillo = lineal("Brillo", "M12 8a4 4 0 1 1 0 8a4 4 0 1 1 0-8z M12 2.5v2 M12 19.5v2 M2.5 12h2 M19.5 12h2 M5.3 5.3l1.4 1.4 M17.3 17.3l1.4 1.4 M5.3 18.7l1.4-1.4 M17.3 6.7l1.4-1.4")
    val Exposicion = lineal("Exposicion", "$CIRCULO_9 M5.6 18.4L18.4 5.6 M6.5 9.5h4 M8.5 7.5v4 M13.5 15h4")
    val Contraste = lineal("Contraste", "$CIRCULO_9 M12 3v18 M12 7h5 M12 11h7 M12 15h6")
    val Realces = lineal("Realces", "$CIRCULO_9 M7 8h10 M5 11h14")
    val Sombras = lineal("Sombras", "$CIRCULO_9 M5 13h14 M7 16h10")
    val Saturacion = lineal("Saturacion", "M12 3l5.3 7.3a6.5 6.5 0 1 1-10.6 0z")
    val Tinte = lineal("Tinte", "M12 3l5.3 7.3a6.5 6.5 0 1 1-10.6 0z M12 9v11.5")
    val Temperatura = lineal("Temperatura", "M10 5a2 2 0 0 1 4 0v9a4 4 0 1 1-4 0z M12 10v7")
    val Nitidez = lineal("Nitidez", "M12 4l8.5 15.5h-17z")
    val Definicion = lineal("Definicion", "M12 4l8.5 15.5h-17z M8.5 14.5h7 M10.3 11h3.4")

    // Decoraciones y herramientas.
    val Pluma = lineal("Pluma", "M4 20l1.2-4.6L15.5 5.1a2.1 2.1 0 0 1 3 3L8.2 18.4z M14 6.6l3 3")
    val Borrador = lineal("Borrador", "M8.5 20H20 M4.6 14.6l9-9a2 2 0 0 1 2.8 0l2.9 2.9a2 2 0 0 1 0 2.8L12 18.6 8.5 20 4.6 16.1a1 1 0 0 1 0-1.5z M9 10l5 5")
    val ColorPuntual = lineal("ColorPuntual", "M14.5 5.5l4 4 M16 3.5a2.1 2.1 0 0 1 3 3l-1.5 1.5-3-3z M15.5 8.5L7 17l-2.5 1.5L6 16l8.5-8.5")
}

/** Tarjeta gris oscuro con radio 20 dp que envuelve los paneles. */
@Composable
fun TarjetaGalaxy(
    modifier: Modifier = Modifier,
    contenido: @Composable () -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(ColoresGalaxy.RadioTarjeta))
            .background(ColoresGalaxy.Tarjeta)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) { contenido() }
}

/**
 * Regla o dial horizontal estilo Galaxy: marcas finas que se desplazan bajo una marca central amarilla fija.
 * Arrastrar desplaza el valor (sin saltar al punto tocado); al pasar por 0 vibra y se pega; doble toque vuelve a 0.
 *
 * [unidadesVisibles] = unidades del valor que caben en el ancho; [pasoMarca] y [pasoMayor] definen las marcas.
 */
@Composable
fun ReglaGalaxy(
    valor: Float,
    rango: ClosedFloatingPointRange<Float>,
    alCambiar: (Float) -> Unit,
    alSoltar: () -> Unit,
    modifier: Modifier = Modifier,
    unidadesVisibles: Float = 60f,
    pasoMarca: Float = 2f,
    pasoMayor: Float = 10f,
    iman: Float = 0.6f,
    habilitada: Boolean = true,
) {
    val haptica = LocalHapticFeedback.current
    val valorActual by rememberUpdatedState(valor)
    val alCambiarActual by rememberUpdatedState(alCambiar)
    val alSoltarActual by rememberUpdatedState(alSoltar)
    val minimo = rango.start
    val maximo = rango.endInclusive

    Canvas(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .pointerInput(habilitada, minimo, maximo) {
                if (!habilitada) return@pointerInput
                detectTapGestures(onDoubleTap = {
                    if (abs(valorActual) > 1e-4f && 0f in rango) {
                        haptica.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        alCambiarActual(0f)
                        alSoltarActual()
                    }
                })
            }
            .pointerInput(habilitada, minimo, maximo, unidadesVisibles) {
                if (!habilitada) return@pointerInput
                var crudo = 0f
                var ultimo = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        crudo = valorActual
                        ultimo = valorActual
                    },
                    onHorizontalDrag = { cambio, dx ->
                        cambio.consume()
                        val pxPorUnidad = (size.width / unidadesVisibles).coerceAtLeast(0.5f)
                        crudo = (crudo - dx / pxPorUnidad).coerceIn(minimo, maximo)
                        val nuevo = if (0f in rango && abs(crudo) < iman) 0f else crudo
                        val cruzaCero = nuevo == 0f && ultimo != 0f ||
                            (ultimo != 0f && nuevo != 0f && sign(ultimo) != sign(nuevo))
                        val tope = (nuevo == minimo || nuevo == maximo) && nuevo != ultimo
                        if (cruzaCero || tope) haptica.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (nuevo != ultimo) {
                            ultimo = nuevo
                            alCambiarActual(nuevo)
                        }
                    },
                    onDragEnd = { alSoltarActual() },
                    onDragCancel = { alSoltarActual() },
                )
            },
    ) {
        val centroX = size.width / 2f
        val pxPorUnidad = size.width / unidadesVisibles
        val cy = size.height / 2f
        val mitad = unidadesVisibles / 2f
        var u = ceil((valor - mitad) / pasoMarca) * pasoMarca
        val fin = valor + mitad
        while (u <= fin) {
            if (u >= minimo - 1e-3f && u <= maximo + 1e-3f) {
                val x = centroX + (u - valor) * pxPorUnidad
                val mayor = abs(u / pasoMayor - (u / pasoMayor).roundToInt()) < 1e-3f
                val alto = if (mayor) 7.dp.toPx() else 4.5.dp.toPx()
                val dist = abs(x - centroX) / centroX.coerceAtLeast(1f)
                val alfa = ((1f - dist) * 1.3f).coerceIn(0.08f, 0.75f) * if (habilitada) 1f else 0.4f
                drawLine(Color.White.copy(alpha = alfa), Offset(x, cy - alto), Offset(x, cy + alto), 1.dp.toPx())
            }
            u += pasoMarca
        }
        drawLine(
            if (habilitada) ColoresGalaxy.Amarillo else ColoresGalaxy.TextoApagado,
            Offset(centroX, cy - 11.dp.toPx()),
            Offset(centroX, cy + 11.dp.toPx()),
            2.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

/** Elemento de una [PildoraIconos]. */
data class ItemPildora(
    val icono: ImageVector,
    val descripcion: String,
    val activo: Boolean = false,
    val habilitado: Boolean = true,
    val alClic: () -> Unit,
)

/** Píldora gris oscura con una fila de iconos; el activo se resalta con un círculo claro. Un `null` dibuja separador. */
@Composable
fun PildoraIconos(items: List<ItemPildora?>, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(ColoresGalaxy.Tarjeta)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            if (item == null) {
                Box(
                    Modifier
                        .padding(horizontal = 6.dp)
                        .width(1.dp)
                        .height(22.dp)
                        .background(Color.White.copy(alpha = 0.25f)),
                )
                return@forEach
            }
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (item.activo) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable(enabled = item.habilitado, onClick = item.alClic),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    item.icono,
                    item.descripcion,
                    tint = if (item.habilitado) ColoresGalaxy.Texto else ColoresGalaxy.TextoApagado,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/**
 * Botón redondo de ajuste (Tono, Ajustar ángulo). Activo: relleno blanco con icono negro.
 * Si [valor] ≠ 0 se muestra el número en lugar del icono, como en One UI.
 */
@Composable
fun BotonTonoGalaxy(
    icono: ImageVector,
    descripcion: String,
    activo: Boolean,
    alClic: () -> Unit,
    modifier: Modifier = Modifier,
    valor: Int = 0,
    habilitado: Boolean = true,
    tamano: Dp = 56.dp,
) {
    val fondo = if (activo) Color.White else ColoresGalaxy.BotonInactivo
    val tinte = when {
        !habilitado -> ColoresGalaxy.TextoApagado
        activo -> Color.Black
        else -> ColoresGalaxy.Texto
    }
    Box(
        modifier
            .size(tamano)
            .clip(CircleShape)
            .background(fondo)
            .clickable(onClick = alClic),
        contentAlignment = Alignment.Center,
    ) {
        if (valor != 0) {
            Text(
                if (valor > 0) "+$valor" else valor.toString(),
                color = if (activo) Color.Black else ColoresGalaxy.Amarillo,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
        } else {
            Icon(icono, descripcion, tint = tinte, modifier = Modifier.size(24.dp))
        }
    }
}

/** Barra inferior de pestañas solo con iconos; la activa en amarillo. */
@Composable
fun BarraPestanasGalaxy(
    iconos: List<Pair<ImageVector, String>>,
    activa: Int,
    alElegir: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(ColoresGalaxy.Fondo)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        iconos.forEachIndexed { i, (icono, nombre) ->
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { alElegir(i) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icono,
                    nombre,
                    tint = if (i == activa) ColoresGalaxy.Amarillo else ColoresGalaxy.Texto,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

/** Opción del menú ⋮ de la barra superior. */
data class OpcionMenuGalaxy(val texto: String, val habilitada: Boolean = true, val alClic: () -> Unit)

/**
 * Barra superior estilo Galaxy: deshacer y rehacer a la izquierda; «Revertir», [textoGuardar] y ⋮ a la derecha.
 * Los textos se ven grises sin cambios y blancos con cambios.
 */
@Composable
fun BarraSuperiorGalaxy(
    puedeDeshacer: Boolean,
    puedeRehacer: Boolean,
    hayCambios: Boolean,
    alDeshacer: () -> Unit,
    alRehacer: () -> Unit,
    alRevertir: () -> Unit,
    alGuardar: () -> Unit,
    opcionesMenu: List<OpcionMenuGalaxy>,
    modifier: Modifier = Modifier,
    alOriginal: (() -> Unit)? = null,
    iconoOriginal: ImageVector? = null,
    textoGuardar: String = "Guardar",
    habilitada: Boolean = true,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = alDeshacer, enabled = puedeDeshacer && habilitada) {
            Icon(IconosGalaxy.Deshacer, "Deshacer", tint = if (puedeDeshacer) ColoresGalaxy.Texto else ColoresGalaxy.TextoApagado)
        }
        IconButton(onClick = alRehacer, enabled = puedeRehacer && habilitada) {
            Icon(IconosGalaxy.Rehacer, "Rehacer", tint = if (puedeRehacer) ColoresGalaxy.Texto else ColoresGalaxy.TextoApagado)
        }
        Spacer(Modifier.weight(1f))
        if (alOriginal != null && iconoOriginal != null) {
            IconoAyuda(iconoOriginal, "Revertir al original", alOriginal, habilitado = habilitada, tinte = ColoresGalaxy.Texto)
        }
        TextoBarraGalaxy("Revertir", hayCambios && habilitada, alRevertir)
        TextoBarraGalaxy(textoGuardar, hayCambios && habilitada, alGuardar)
        Box {
            IconButton(onClick = { menu = true }, enabled = habilitada) {
                Icon(IconosGalaxy.Mas, "Más opciones", tint = ColoresGalaxy.Texto)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                opcionesMenu.forEach { op ->
                    DropdownMenuItem(
                        text = { Text(op.texto) },
                        enabled = op.habilitada,
                        onClick = {
                            menu = false
                            op.alClic()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TextoBarraGalaxy(texto: String, activo: Boolean, alClic: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = activo, onClick = alClic)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            texto,
            color = if (activo) ColoresGalaxy.Texto else ColoresGalaxy.TextoApagado,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * Diálogo inferior «¿Guardar los cambios o descartarlos?» con Cancelar | Descartar | Guardar.
 * Se coloca al final del contenedor raíz (ocupa toda la pantalla con un velo); tocar el velo cancela.
 */
@Composable
fun DialogoSalirGalaxy(
    alCancelar: () -> Unit,
    alDescartar: () -> Unit,
    alGuardar: () -> Unit,
    pregunta: String = "¿Guardar los cambios o descartarlos?",
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = alCancelar),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .padding(horizontal = 12.dp, vertical = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Color(0xFF2A2A2A))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(horizontal = 20.dp, vertical = 20.dp),
        ) {
            Text(pregunta, color = ColoresGalaxy.Texto, fontSize = 16.sp)
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BotonDialogoGalaxy("Cancelar", alCancelar, Modifier.weight(1f))
                SeparadorDialogo()
                BotonDialogoGalaxy("Descartar", alDescartar, Modifier.weight(1f))
                SeparadorDialogo()
                BotonDialogoGalaxy("Guardar", alGuardar, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SeparadorDialogo() {
    Box(Modifier.width(1.dp).height(18.dp).background(Color.White.copy(alpha = 0.3f)))
}

@Composable
private fun BotonDialogoGalaxy(texto: String, alClic: () -> Unit, modifier: Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = alClic)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(texto, color = ColoresGalaxy.Texto, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

/** Fila de subpestañas de texto (Decoraciones: Dibujar / Stickers / Texto); la activa en amarillo. */
@Composable
fun SubpestanasGalaxy(
    etiquetas: List<String>,
    activa: Int,
    alElegir: (Int) -> Unit,
    modifier: Modifier = Modifier,
    habilitadas: (Int) -> Boolean = { true },
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
        etiquetas.forEachIndexed { i, t ->
            val hab = habilitadas(i)
            Text(
                t,
                color = when {
                    i == activa -> ColoresGalaxy.Amarillo
                    hab -> ColoresGalaxy.Texto
                    else -> ColoresGalaxy.TextoApagado
                },
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = hab) { alElegir(i) }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}
