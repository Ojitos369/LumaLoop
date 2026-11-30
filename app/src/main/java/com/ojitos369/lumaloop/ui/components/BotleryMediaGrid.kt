package com.ojitos369.lumaloop.ui.components

import android.net.Uri
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ojitos369.lumaloop.ui.screens.MediaItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

private val AzulSeleccion = Color(0xFF2196F3)

/**
 * Cuadrícula de borde a borde con el zoom continuo de botlery. Un solo `pointerInput` reparte los gestos:
 * dos dedos = zoom continuo (no en modo selección); pulsación larga = inicia selección y arrastrar selecciona
 * (o deselecciona, según el estado inicial de la celda) el rango continuo, con auto-scroll en los bordes
 * superior/inferior; lo demás pasa al desplazamiento y al toque de las celdas.
 *
 * Toda celda ocupa `1.dp` de separación y respeta [thumbnailAspectRatio] (ancho/alto, > 0), salvo en el nivel de
 * proporción original (2 columnas), donde cada fila se justifica con la proporción real de cada medio.
 * [onListTouch] se llama en cada primer dedo que toca la lista.
 */
@Composable
fun BotleryMediaGrid(
    items: List<MediaItem>,
    columns: Int,
    onColumnsChange: (Int) -> Unit,
    gridState: LazyGridState,
    contentPadding: PaddingValues,
    selectedUris: Set<Uri>,
    thumbnailAspectRatio: Float,
    onTapItem: (MediaItem) -> Unit,
    onToggleSelection: (Uri) -> Unit,
    onRangeSelection: (Set<Uri>) -> Unit,
    onListTouch: () -> Unit,
    itemBoundsRegistry: MutableMap<Uri, Rect>? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val densidad = LocalDensity.current
    val dir = LocalLayoutDirection.current
    val alcance = rememberCoroutineScope()
    val ratio = thumbnailAspectRatio.coerceIn(0.1f, 10f)
    val zoom = remember { BotleryZoom(columns, alcance) }
    val bitmaps = remember { BotleryBitmaps(context.applicationContext) }
    SideEffect { zoom.sincronizar(columns) }

    val itemsAhora by rememberUpdatedState(items)
    val seleccionAhora by rememberUpdatedState(selectedUris)
    val modoSeleccionAhora by rememberUpdatedState(selectedUris.isNotEmpty())
    val onColumnsChangeAhora by rememberUpdatedState(onColumnsChange)
    val onToggleAhora by rememberUpdatedState(onToggleSelection)
    val onRangoAhora by rememberUpdatedState(onRangeSelection)
    val onTocarListaAhora by rememberUpdatedState(onListTouch)
    var tamano by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }

    LaunchedEffect(Unit) {
        zoom.reducido = android.provider.Settings.Global.getFloat(
            context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
        ) == 0f
    }

    // Lo que el lienzo no halló en caché se pide (lotes pequeños) mientras el lienzo está visible.
    LaunchedEffect(zoom) {
        snapshotFlow { zoom.lienzo }.collectLatest { visible ->
            while (visible) {
                if (bitmaps.faltantes.isNotEmpty()) {
                    val lote = bitmaps.faltantes.values.take(12)
                    lote.forEach { bitmaps.faltantes.remove(it.uri) }
                    coroutineScope { lote.map { async { bitmaps.cargar(it, 256) } }.awaitAll() }
                }
                delay(32)
            }
        }
    }

    // Precarga en reposo de lo que verían los niveles vecinos (más columnas = más celdas), para que el pellizco no pinte vacío.
    LaunchedEffect(zoom, items, tamano, ratio) {
        if (tamano.width <= 0 || items.isEmpty()) return@LaunchedEffect
        snapshotFlow { gridState.firstVisibleItemIndex }.collectLatest { primero ->
            delay(300)
            val nivel = BotleryColumnLevels.last()
            val r = zoom.rejilla(nivel)
            val filasVista = (tamano.height / r.paso.coerceAtLeast(1)) + 2
            val desde = primero.coerceIn(0, items.size)
            val hasta = minOf(items.size, desde + nivel * filasVista)
            for (i in desde until hasta) {
                if (zoom.ocupado) break
                if (bitmaps.peek(items[i].uri) == null) bitmaps.cargar(items[i], 256)
            }
        }
    }

    val fondo = MaterialTheme.colorScheme.background
    val colorMarcador = MaterialTheme.colorScheme.surfaceVariant
    val pinturas = remember(colorMarcador) {
        arrayOf(
            android.graphics.Paint().apply { color = colorMarcador.toArgb() },
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG),
        )
    }

    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged { tamano = it; if (!zoom.ocupado) zoom.tamano = it }
            .pointerInput(Unit) {
                val zonaBorde = 72.dp.toPx()
                awaitEachGesture {
                    val primero = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    onTocarListaAhora()
                    val inicio = primero.position
                    val limite = viewConfiguration.longPressTimeoutMillis
                    var fase = 0 // 0 espera, 1 zoom, 2 selección, 3 desplazamiento libre
                    var anclaIdx = -1
                    var seleccionar = true
                    var base: Set<Uri> = emptySet()
                    var pos = inicio
                    var trabajoBorde: Job? = null

                    fun actualizarRango(p: Offset) {
                        if (anclaIdx < 0) return
                        val k = zoom.indiceEn(p, gridState)
                        if (k < 0) return
                        val lista = itemsAhora
                        val rango = lista.subList(minOf(anclaIdx, k), maxOf(anclaIdx, k) + 1).mapTo(LinkedHashSet()) { it.uri }
                        onRangoAhora(if (seleccionar) base + rango else base - rango)
                    }

                    try {
                        while (true) {
                            val evento: PointerEvent? = if (fase == 0) {
                                withTimeoutOrNull<PointerEvent>(limite) {
                                    while (true) {
                                        val e = awaitPointerEvent(PointerEventPass.Initial)
                                        val n = e.changes.count { it.pressed }
                                        val c = e.changes.firstOrNull { it.id == primero.id }
                                        if (n == 0 || (n >= 2 && !modoSeleccionAhora)) return@withTimeoutOrNull e
                                        if (c != null && (c.position - inicio).getDistance() > viewConfiguration.touchSlop) {
                                            return@withTimeoutOrNull e
                                        }
                                    }
                                    @Suppress("UNREACHABLE_CODE")
                                    error("inalcanzable")
                                }
                            } else awaitPointerEvent(PointerEventPass.Initial)

                            if (evento == null) {
                                // Pulsación larga sin moverse: entra o amplía la selección.
                                val i = zoom.indiceEn(inicio, gridState)
                                val lista = itemsAhora
                                if (i >= 0 && i < lista.size) {
                                    val uri = lista[i].uri
                                    val estabaSeleccionada = uri in seleccionAhora
                                    fase = 2
                                    anclaIdx = i
                                    // Si la celda ya estaba seleccionada el arrastre deselecciona; si no, selecciona.
                                    seleccionar = !estabaSeleccionada
                                    base = if (estabaSeleccionada) seleccionAhora - uri else seleccionAhora + uri
                                    onToggleAhora(uri)
                                    trabajoBorde = alcance.launch {
                                        while (isActive) {
                                            val y = pos.y
                                            val alto = size.height.toFloat()
                                            val v = when {
                                                y < zonaBorde -> -((zonaBorde - y) / zonaBorde) * 30f
                                                y > alto - zonaBorde -> ((y - (alto - zonaBorde)) / zonaBorde) * 30f
                                                else -> 0f
                                            }
                                            if (v != 0f) {
                                                gridState.scrollBy(v)
                                                actualizarRango(pos)
                                            }
                                            delay(16)
                                        }
                                    }
                                } else fase = 3
                                continue
                            }

                            val presionados = evento.changes.count { it.pressed }
                            if (presionados == 0) {
                                // El levantamiento de un zoom o de una selección no debe contar como toque de celda.
                                if (fase == 1 || fase == 2) evento.changes.forEach { it.consume() }
                                break
                            }
                            if (presionados >= 2 && fase != 2 && !modoSeleccionAhora) {
                                if (fase != 1) {
                                    fase = 1
                                    zoom.iniciar(evento.calculateCentroid(useCurrent = true), size)
                                }
                                val z = evento.calculateZoom()
                                if (z != 1f) zoom.mover(z)
                                evento.changes.forEach { it.consume() }
                                continue
                            }
                            if (fase == 1 && presionados < 2) {
                                // Un dedo queda tras el zoom: no hace nada hasta soltar.
                                evento.changes.forEach { it.consume() }
                                continue
                            }
                            val c = evento.changes.firstOrNull { it.id == primero.id } ?: evento.changes.first()
                            when (fase) {
                                0 -> if ((c.position - inicio).getDistance() > viewConfiguration.touchSlop) fase = 3
                                2 -> {
                                    pos = c.position
                                    actualizarRango(pos)
                                    evento.changes.forEach { it.consume() }
                                }
                            }
                        }
                    } finally {
                        trabajoBorde?.cancel()
                        if (fase == 1) zoom.soltar(gridState) { onColumnsChangeAhora(it) }
                    }
                }
            },
    ) {
        zoom.estadoBase = gridState
        zoom.items = items
        zoom.ratio = ratio
        zoom.bitmaps = bitmaps
        with(densidad) {
            zoom.padSup = contentPadding.calculateTopPadding().roundToPx()
            zoom.padInf = contentPadding.calculateBottomPadding().roundToPx()
            zoom.padIzq = contentPadding.calculateLeftPadding(dir).roundToPx()
            zoom.padDer = contentPadding.calculateRightPadding(dir).roundToPx()
            zoom.sep = 1.dp.roundToPx()
        }
        if (!zoom.ocupado && tamano.width > 0) zoom.tamano = tamano

        val cols = zoom.base
        val proporcion = cols == NIVEL_PROPORCION && zoom.tamano.width > 0
        val px = if (proporcion) 640 else if (cols <= 3) 512 else 256
        val modoSeleccion = selectedUris.isNotEmpty()
        // Cuadrícula real: solo la del nivel de reposo (durante el gesto no cambia ni se recompone).
        if (proporcion) {
            // Nivel de proporción original: filas justificadas sobre Fixed(SUBCOLUMNAS), la misma aritmética que el lienzo.
            val r = zoom.rejilla(cols)
            key(NIVEL_PROPORCION) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(SUBCOLUMNAS),
                    state = gridState,
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(
                        items,
                        key = { _, it -> it.uri.toString() },
                        span = { i, _ -> GridItemSpan(if (i < r.spanDe.size) r.spanDe[i] else SUBCOLUMNAS) },
                    ) { i, item ->
                        val alto = if (i < r.filaDe.size) r.filaAlto[r.filaDe[i]] else 1
                        val fin = i >= r.finDeFila.size || r.finDeFila[i]
                        Box(Modifier.height(with(densidad) { alto.toDp() }).padding(end = if (fin) 0.dp else 1.dp)) {
                            BotleryCelda(
                                item = item,
                                seleccionada = item.uri in selectedUris,
                                modoSeleccion = modoSeleccion,
                                ratio = null,
                                bitmaps = bitmaps,
                                px = px,
                                ajustar = true,
                                onTap = { onTapItem(item) },
                                registry = itemBoundsRegistry,
                            )
                        }
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(cols),
                state = gridState,
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(1.dp),
                horizontalArrangement = Arrangement.spacedBy(1.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(items, key = { it.uri.toString() }) { item ->
                    BotleryCelda(
                        item = item,
                        seleccionada = item.uri in selectedUris,
                        modoSeleccion = modoSeleccion,
                        ratio = ratio,
                        bitmaps = bitmaps,
                        px = px,
                        onTap = { onTapItem(item) },
                        registry = itemBoundsRegistry,
                    )
                }
            }
        }

        // Lienzo de la transición: lee el estado del gesto solo en la fase de dibujo.
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                if (!zoom.lienzo) return@drawBehind
                bitmaps.version.let { } // lee el estado: redibuja al llegar miniaturas
                drawRect(fondo)
                val e = zoom.efectivo
                val (lo, hi) = zoom.par(e)
                val niveles = if (lo == hi) intArrayOf(hi) else intArrayOf(hi, lo)
                val alfaLo = zoom.alfaBajo()
                val piv = zoom.pivote
                drawIntoCanvas { lc ->
                    val nc = lc.nativeCanvas
                    for (c in niveles) {
                        val alfa = if (c == hi) 255 else (alfaLo * 255).roundToInt()
                        if (alfa <= 0) continue
                        val s = c / e
                        val r = zoom.rejilla(c)
                        val y0 = zoom.padSup - zoom.desplazamiento(c)
                        val desde = piv.y - piv.y / s
                        val hasta = piv.y + (size.height - piv.y) / s
                        nc.save()
                        nc.scale(s, s, piv.x, piv.y)
                        botleryPintarNivel(nc, r, zoom.items, y0, desde, hasta, alfa, bitmaps, pinturas[0], pinturas[1])
                        nc.restore()
                    }
                }
            },
        )
    }
}

/** Celda: miniatura (de la caché compartida con el lienzo), escala al seleccionar, marca azul y badges. */
@Composable
private fun BotleryCelda(
    item: MediaItem,
    seleccionada: Boolean,
    modoSeleccion: Boolean,
    ratio: Float?,
    bitmaps: BotleryBitmaps,
    px: Int,
    ajustar: Boolean = false,
    onTap: () -> Unit,
    registry: MutableMap<Uri, Rect>?,
) {
    val escala by animateFloatAsState(
        if (seleccionada) 0.86f else 1f,
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "escala-celda",
    )
    val miniatura by produceState<ImageBitmap?>(bitmaps.peek(item.uri), item.uri, px, ajustar) {
        bitmaps.cargar(item, px, ajustar)?.let { value = it }
    }
    DisposableEffect(item.uri, registry) { onDispose { registry?.remove(item.uri) } }
    Box(
        Modifier
            .then(if (ratio != null) Modifier.aspectRatio(ratio) else Modifier.fillMaxSize())
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .onGloballyPositioned { coords -> registry?.set(item.uri, coords.boundsInRoot()) }
            .clickable(onClick = onTap),
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { scaleX = escala; scaleY = escala }) {
            miniatura?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            if (item.isVideo) {
                Pildora(Modifier.align(Alignment.BottomEnd).padding(4.dp)) {
                    Icon(Icons.Filled.PlayArrow, "Video", tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }
            if (item.tags.isNotEmpty()) {
                Pildora(Modifier.align(Alignment.BottomStart).padding(4.dp)) {
                    Text("#${item.tags.size}", color = Color.White, fontSize = 10.sp, maxLines = 1)
                }
            }
        }
        if (modoSeleccion) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (seleccionada) AzulSeleccion else Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center,
            ) {
                if (seleccionada) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(15.dp))
                else Box(Modifier.size(16.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)))
            }
        }
    }
}

@Composable
private fun Pildora(modifier: Modifier, contenido: @Composable () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.5f))
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { contenido() }
}
