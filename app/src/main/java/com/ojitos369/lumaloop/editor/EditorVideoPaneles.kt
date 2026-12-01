package com.ojitos369.lumaloop.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ojitos369.lumaloop.editor.logica.AjusteTono
import com.ojitos369.lumaloop.editor.logica.FiltroGalaxy
import com.ojitos369.lumaloop.editor.logica.ProporcionRecorte
import com.ojitos369.lumaloop.editor.logica.TonoGalaxy
import kotlin.math.roundToInt

/** Subpanel de Transformar abierto (null = la píldora de 4 iconos). */
internal enum class SubpanelTransformar { PROPORCION, ANGULO }

/** Modos de Ajustar ángulo (Enderezar, Perspectiva H y Perspectiva V). */
internal enum class ModoAnguloVideo(val titulo: String, val icono: androidx.compose.ui.graphics.vector.ImageVector) {
    ENDEREZAR("Enderezar", IconosGalaxy.Enderezar),
    PERSPECTIVA_H("Perspectiva horizontal", IconosGalaxy.PerspectivaH),
    PERSPECTIVA_V("Perspectiva vertical", IconosGalaxy.PerspectivaV),
}

/** Opciones de la fila de Proporción como la galería; ORIGINAL se resuelve en la edición (el enum compartido no lo tiene). */
internal enum class OpcionProporcionVideo(val etiqueta: String, val prop: ProporcionRecorte?) {
    ORIGINAL("Original", null),
    PERSONALIZADA("Personalizada", ProporcionRecorte.LIBRE),
    WALLPAPER("Wallpaper", ProporcionRecorte.WALLPAPER),
    R_1_1("1:1", ProporcionRecorte.R_1_1),
    R_4_3("4:3", ProporcionRecorte.R_4_3),
    R_16_9("16:9", ProporcionRecorte.R_16_9),
    ;

    companion object {
        fun de(e: EdicionVideo): OpcionProporcionVideo =
            if (e.proporcionOriginal) ORIGINAL else entries.firstOrNull { it.prop == e.proporcion } ?: PERSONALIZADA
    }
}

// ---- Transformar ----

@Composable
internal fun PanelTransformarVideo(
    e: EdicionVideo,
    subpanel: SubpanelTransformar?,
    modoAngulo: ModoAnguloVideo,
    alModoAngulo: (ModoAnguloVideo) -> Unit,
    alSubpanel: (SubpanelTransformar?) -> Unit,
    alVoltear: () -> Unit,
    alRotar: () -> Unit,
    alProporcion: (OpcionProporcionVideo, vertical: Boolean) -> Unit,
    alEnderezado: (Float) -> Unit,
    alPerspectivaH: (Float) -> Unit,
    alPerspectivaV: (Float) -> Unit,
    alSoltarAngulo: () -> Unit,
) {
    when (subpanel) {
        null -> PildoraIconos(
            listOf(
                ItemPildora(IconosGalaxy.Voltear, "Voltear", alClic = alVoltear),
                ItemPildora(IconosGalaxy.Rotar, "Rotar", alClic = alRotar),
                ItemPildora(IconosGalaxy.Proporcion, "Proporción") { alSubpanel(SubpanelTransformar.PROPORCION) },
                ItemPildora(IconosGalaxy.AjustarAngulo, "Ajustar ángulo") { alSubpanel(SubpanelTransformar.ANGULO) },
            ),
        )
        SubpanelTransformar.PROPORCION -> TarjetaGalaxy(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            val opcion = OpcionProporcionVideo.de(e)
            val orientable = opcion != OpcionProporcionVideo.ORIGINAL && opcion != OpcionProporcionVideo.PERSONALIZADA
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.alpha(if (orientable) 1f else 0.4f)) {
                    listOf(true to IconosGalaxy.Vertical, false to IconosGalaxy.Horizontal).forEach { (vert, icono) ->
                        val activo = orientable && e.vertical == vert
                        Box(
                            Modifier.size(36.dp).clip(RoundedCornerShape(8.dp))
                                .background(if (activo) Color.White else Color.Transparent)
                                .clickable(enabled = orientable) { alProporcion(opcion, vert) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(icono, if (vert) "Vertical" else "Horizontal", tint = if (activo) Color.Black else ColoresGalaxy.Texto, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OpcionProporcionVideo.entries.forEach { o ->
                        val activa = o == opcion
                        Text(
                            o.etiqueta,
                            color = if (activa) ColoresGalaxy.Texto else ColoresGalaxy.TextoApagado,
                            fontWeight = if (activa) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 14.sp,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { alProporcion(o, e.vertical) }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
        SubpanelTransformar.ANGULO -> TarjetaGalaxy(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            // La regla de Enderezar muestra el ángulo visible: con volteo el giro del modelo se ve reflejado.
            val enderezadoVisible = if (e.volteado) -e.enderezado else e.enderezado
            val valorActual = when (modoAngulo) {
                ModoAnguloVideo.ENDEREZAR -> enderezadoVisible
                ModoAnguloVideo.PERSPECTIVA_H -> e.perspectivaH
                ModoAnguloVideo.PERSPECTIVA_V -> e.perspectivaV
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(modoAngulo.titulo, color = ColoresGalaxy.Texto, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    ModoAnguloVideo.entries.forEach { m ->
                        val v = when (m) {
                            ModoAnguloVideo.ENDEREZAR -> enderezadoVisible
                            ModoAnguloVideo.PERSPECTIVA_H -> e.perspectivaH
                            ModoAnguloVideo.PERSPECTIVA_V -> e.perspectivaV
                        }
                        BotonTonoGalaxy(
                            icono = m.icono,
                            descripcion = m.titulo,
                            activo = m == modoAngulo,
                            alClic = { alModoAngulo(m) },
                            valor = v.roundToInt(),
                            tamano = 48.dp,
                        )
                    }
                }
                Text(
                    if (modoAngulo == ModoAnguloVideo.ENDEREZAR) "${valorActual.roundToInt()}°" else "${valorActual.roundToInt()}",
                    color = ColoresGalaxy.Texto,
                    fontSize = 12.sp,
                )
                if (modoAngulo == ModoAnguloVideo.ENDEREZAR) {
                    ReglaGalaxy(
                        valor = enderezadoVisible,
                        rango = -EnderezadoVideo.MAXIMO..EnderezadoVideo.MAXIMO,
                        alCambiar = { alEnderezado(if (e.volteado) -it else it) },
                        alSoltar = alSoltarAngulo,
                        unidadesVisibles = 30f,
                        pasoMarca = 1f,
                        pasoMayor = 5f,
                        iman = 0.4f,
                    )
                } else {
                    ReglaGalaxy(
                        valor = valorActual,
                        rango = -100f..100f,
                        alCambiar = {
                            val v = it.roundToInt().toFloat()
                            if (modoAngulo == ModoAnguloVideo.PERSPECTIVA_H) alPerspectivaH(v) else alPerspectivaV(v)
                        },
                        alSoltar = alSoltarAngulo,
                        unidadesVisibles = 100f,
                        pasoMarca = 4f,
                        pasoMayor = 20f,
                    )
                }
            }
        }
    }
}

// ---- Audio ----

@Composable
internal fun PanelAudioVideo(
    e: EdicionVideo,
    bandaSonora: String?,
    alSilenciar: () -> Unit,
    alVolumen: (Int) -> Unit,
    alSoltarVolumen: () -> Unit,
    alAgregarBanda: () -> Unit,
    alQuitarBanda: () -> Unit,
) {
    val conReemplazo = e.modoAudio == ModoAudioVideo.REEMPLAZO
    val mudo = e.silenciar || conReemplazo
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Sonido del video", color = ColoresGalaxy.Texto, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = alAgregarBanda).padding(vertical = 6.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    bandaSonora ?: "Agregar banda sonora",
                    color = ColoresGalaxy.Texto, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(170.dp),
                )
                Icon(IconosVideoGalaxy.Siguiente, null, tint = ColoresGalaxy.Texto, modifier = Modifier.size(16.dp))
            }
            if (conReemplazo) BotonIconoGalaxyV(IconosVideoGalaxy.Cerrar, "Quitar banda sonora", true, alQuitarBanda, tam = 36.dp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            BotonIconoGalaxyV(
                if (mudo) IconosVideoGalaxy.AltavozSilenciado else IconosVideoGalaxy.Altavoz,
                if (mudo) "Activar sonido" else "Silenciar",
                !conReemplazo,
                alSilenciar,
                tam = 40.dp,
            )
            DeslizadorVolumenGalaxy(
                valor = if (mudo) 0 else e.volumen,
                habilitado = !conReemplazo,
                alCambiar = alVolumen,
                alSoltar = alSoltarVolumen,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

// ---- Filtros y Tono ----

@Composable
internal fun PanelFiltrosVideo(
    filtroActual: FiltroGalaxy,
    intensidad: Float,
    miniaturas: Map<FiltroGalaxy, ImageBitmap>,
    alElegir: (FiltroGalaxy) -> Unit,
    alCambiarIntensidad: (Float) -> Unit,
    alSoltarIntensidad: () -> Unit,
) {
    var verIntensidadSel by remember { mutableStateOf(false) }
    val verIntensidad = verIntensidadSel && filtroActual != FiltroGalaxy.ORIGINAL
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(
            if (verIntensidad) "${filtroActual.etiqueta}  ${(intensidad * 100f).roundToInt()}" else filtroActual.etiqueta,
            color = ColoresGalaxy.Texto,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(10.dp))
        if (verIntensidad) {
            ReglaGalaxy(
                valor = intensidad * 100f,
                rango = 0f..100f,
                alCambiar = { alCambiarIntensidad((it.roundToInt() / 100f).coerceIn(0f, 1f)) },
                alSoltar = alSoltarIntensidad,
                unidadesVisibles = 60f,
                pasoMarca = 2f,
                pasoMayor = 10f,
                iman = 0f,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            itemsIndexed(FiltroGalaxy.entries) { i, f ->
                if (i == 1) PuntoSeparadorVideo()
                val seleccionado = f == filtroActual
                val thumb = miniaturas[f] ?: miniaturas[FiltroGalaxy.ORIGINAL]
                Box(
                    Modifier
                        .size(60.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ColoresGalaxy.Tarjeta)
                        .border(
                            width = if (seleccionado) 2.dp else 0.dp,
                            color = if (seleccionado) Color.White else Color.Transparent,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .clickable {
                            if (seleccionado && f != FiltroGalaxy.ORIGINAL) {
                                verIntensidadSel = !verIntensidad
                            } else {
                                verIntensidadSel = false
                                alElegir(f)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (thumb != null) {
                        Image(
                            bitmap = thumb,
                            contentDescription = f.etiqueta,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(if (seleccionado) 3.dp else 0.dp)
                                .clip(RoundedCornerShape(9.dp)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PuntoSeparadorVideo() {
    Box(
        Modifier
            .padding(horizontal = 2.dp)
            .size(4.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.6f)),
    )
}

internal fun iconoDeAjusteTono(a: AjusteTono) = when (a) {
    AjusteTono.BALANCE_LUZ -> IconosGalaxy.BalanceLuz
    AjusteTono.BRILLO -> IconosGalaxy.Brillo
    AjusteTono.EXPOSICION -> IconosGalaxy.Exposicion
    AjusteTono.CONTRASTE -> IconosGalaxy.Contraste
    AjusteTono.REALCES -> IconosGalaxy.Realces
    AjusteTono.SOMBRAS -> IconosGalaxy.Sombras
    AjusteTono.SATURACION -> IconosGalaxy.Saturacion
    AjusteTono.TINTE -> IconosGalaxy.Tinte
    AjusteTono.TEMPERATURA -> IconosGalaxy.Temperatura
    AjusteTono.NITIDEZ -> IconosGalaxy.Nitidez
    AjusteTono.DEFINICION -> IconosGalaxy.Definicion
}

/** 11 ajustes de tono con regla -100..100; sin «Auto» en video, como Samsung. */
@Composable
internal fun PanelTonoVideo(
    tono: TonoGalaxy,
    activo: AjusteTono,
    alElegir: (AjusteTono) -> Unit,
    alCambiar: (Int) -> Unit,
    alSoltar: () -> Unit,
) {
    val soportado = CalculoEditorVideo.tonoSoportadoEnVideo(activo)
    val estadoLista = rememberLazyListState(initialFirstVisibleItemIndex = activo.ordinal)
    LaunchedEffect(activo) { estadoLista.animateScrollToItem(activo.ordinal) }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(
            if (soportado) activo.etiqueta else "${activo.etiqueta} (no disponible en video)",
            color = ColoresGalaxy.Texto,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(10.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val lado = 56.dp
            val margen = ((maxWidth - lado) / 2).coerceAtLeast(0.dp)
            LazyRow(
                state = estadoLista,
                contentPadding = PaddingValues(horizontal = margen),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(AjusteTono.entries) { _, a ->
                    BotonTonoGalaxy(
                        icono = iconoDeAjusteTono(a),
                        descripcion = a.etiqueta,
                        activo = a == activo,
                        alClic = { alElegir(a) },
                        valor = tono[a],
                        habilitado = CalculoEditorVideo.tonoSoportadoEnVideo(a),
                        tamano = lado,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        ReglaGalaxy(
            valor = tono[activo].toFloat(),
            rango = -100f..100f,
            alCambiar = { alCambiar(it.roundToInt()) },
            alSoltar = alSoltar,
            unidadesVisibles = 100f,
            pasoMarca = 4f,
            pasoMayor = 4f,
            habilitada = soportado,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

// ---- ⋮ › Tamaño y formato ----

@Composable
internal fun HojaTamanoFormatoVideo(
    salidaAncho: Int,
    salidaAlto: Int,
    ladoCorto: Int?,
    codec: CodecVideo,
    alElegir: (ladoCorto: Int?, codec: CodecVideo) -> Unit,
    alListo: () -> Unit,
) {
    var lado by remember { mutableStateOf(ladoCorto) }
    var cod by remember { mutableStateOf(codec) }
    var codecAbierto by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = alListo),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color(0xFF2E2E2E))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(horizontal = 24.dp, vertical = 20.dp),
        ) {
            Text("Tamaño y formato", color = ColoresGalaxy.Texto, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Subtitulo("Resolución")
            val opciones = listOf<Int?>(null) + CalculoEditorVideo.resolucionesMenores(salidaAncho, salidaAlto)
            opciones.forEach { o ->
                val (w, h) = CalculoEditorVideo.dimensionesConLado(salidaAncho, salidaAlto, o)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { lado = o; alElegir(lado, cod) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = lado == o, onClick = { lado = o; alElegir(lado, cod) },
                        colors = RadioButtonDefaults.colors(selectedColor = Color(0xFF3E91FF), unselectedColor = ColoresGalaxy.TextoApagado),
                    )
                    Text(if (o == null) "Original (${w}x$h)" else "${w}x$h", color = ColoresGalaxy.Texto, fontSize = 16.sp)
                }
            }
            Subtitulo("Códec de video")
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable { codecAbierto = !codecAbierto }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(cod.etiqueta, color = ColoresGalaxy.Texto, fontSize = 16.sp)
                Text("  ▾", color = ColoresGalaxy.Texto, fontSize = 16.sp)
            }
            if (codecAbierto) CodecVideo.entries.forEach { c ->
                Text(
                    c.etiqueta, color = if (c == cod) ColoresGalaxy.Amarillo else ColoresGalaxy.Texto, fontSize = 15.sp,
                    modifier = Modifier.fillMaxWidth().clickable { cod = c; codecAbierto = false; alElegir(lado, cod) }.padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                )
            }
            Text(
                "Listo", color = ColoresGalaxy.Texto, fontWeight = FontWeight.Bold, fontSize = 17.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 16.dp).clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = alListo).padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun Subtitulo(texto: String) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(texto, color = ColoresGalaxy.TextoApagado, fontSize = 14.sp)
        Canvas(Modifier.weight(1f).padding(start = 10.dp).height(2.dp)) {
            drawLine(
                ColoresGalaxy.TextoApagado, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.5f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 5f)),
            )
        }
    }
}
