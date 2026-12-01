package com.ojitos369.lumaloop.editor

import android.app.Activity
import android.app.RecoverableSecurityException
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoFrameProcessor
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import com.ojitos369.lumaloop.editor.datos.Ediciones
import com.ojitos369.lumaloop.editor.datos.Medio
import com.ojitos369.lumaloop.editor.logica.AjusteTono
import com.ojitos369.lumaloop.editor.logica.ColorGalaxy
import com.ojitos369.lumaloop.editor.logica.FiltroGalaxy
import com.ojitos369.lumaloop.editor.logica.PilaHistorial
import com.ojitos369.lumaloop.editor.logica.ProporcionRecorte
import com.ojitos369.lumaloop.editor.logica.RecorteNormalizado
import com.ojitos369.lumaloop.editor.logica.TonoGalaxy
import com.ojitos369.lumaloop.editor.logica.marcoAjustado
import com.ojitos369.lumaloop.editor.logica.ratioEfectivo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import com.ojitos369.lumaloop.editor.CalculoEditorVideo as Calc

/** Pestañas en el orden de la galería Galaxy. */
private enum class PestanaVideo(val titulo: String, val icono: ImageVector) {
    RECORTAR("Recortar", IconosVideoGalaxy.Recortar),
    TRANSFORMAR("Transformar", IconosGalaxy.Transformar),
    FILTROS("Filtros", IconosGalaxy.Filtros),
    TONO("Tono", IconosGalaxy.Tono),
    DECORACIONES("Decoraciones", IconosGalaxy.Decoraciones),
    AUDIO("Audio", IconosVideoGalaxy.Altavoz),
}

/**
 * Editor de video a pantalla completa con el aspecto y el uso del de la galería Galaxy: barra superior con deshacer,
 * rehacer, revertir al original, Revertir, Guardar (sobre el original, con respaldo) y ⋮ (Guardar como copia); pestañas de solo iconos (Recortar, Transformar, Filtros, Tono, Decoraciones,
 * Audio). Único agregado: zoom con pellizco en la tira de Recortar. La edición son parámetros ([EdicionVideo]) que la
 * vista previa interpreta en vivo y Transformer aplica al guardar (MP4 a un temporal que luego reemplaza al original o
 * se guarda como copia). Un video ya editado aquí se reabre sobre su original con los parámetros guardados.
 * [alCerrar] recibe `true` si se guardó (sobre el original o como copia).
 */
@Composable
fun EditorVideo(medio: Medio, alCerrar: (guardado: Boolean) -> Unit) {
    val contexto = LocalContext.current
    // Barras del sistema claras sobre fondo negro (como el editor de imagen).
    val vista = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(Unit) {
        val control = (contexto as? android.app.Activity)?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, vista) }
        val previoStatus = control?.isAppearanceLightStatusBars
        val previoNav = control?.isAppearanceLightNavigationBars
        control?.isAppearanceLightStatusBars = false
        control?.isAppearanceLightNavigationBars = false
        onDispose {
            if (previoStatus != null) control.isAppearanceLightStatusBars = previoStatus
            if (previoNav != null) control.isAppearanceLightNavigationBars = previoNav
        }
    }
    // Edición previa de este editor: se reabre sobre el original guardado con sus parámetros (como la imagen).
    var carga by remember(medio.id) { mutableStateOf<Triple<Uri, VideoGuardado?, Boolean>?>(null) }
    LaunchedEffect(medio.id) {
        val previa = Ediciones.edicionGuardada(contexto, medio.id, medio.uri)
            ?.let { (f, json) -> ParametrosVideo.decodificar(json)?.let { f to it } }
        carga = Triple(previa?.first?.let(Uri::fromFile) ?: medio.uri, previa?.second, Ediciones.tieneRespaldo(contexto, medio.id))
    }
    val c = carga
    if (c == null) Box(Modifier.fillMaxSize().background(ColoresGalaxy.Fondo))
    else key(c) { EditorVideoCargado(medio, c.first, c.second, c.third, alCerrar) }
}

/** Icono «restaurar» (reloj con flecha) para volver al original, el mismo que el del editor de imagen. */
private val IconoOriginalVideo: ImageVector = ImageVector.Builder("Original", 24.dp, 24.dp, 24f, 24f).apply {
    addPath(
        pathData = PathParser().parsePathString(
            "M13 3a9 9 0 0 0-9 9H1l3.89 3.89.07.14L9 12H6c0-3.87 3.13-7 7-7s7 3.13 7 7-3.13 7-7 7c-1.93 0-3.68-.79-4.94-2.06l-1.42 1.42A8.954 8.954 0 0 0 13 21a9 9 0 0 0 0-18zm-1 5v5l4.28 2.54.72-1.21-3.5-2.08V8H12z",
        ).toNodes(),
        pathFillType = PathFillType.NonZero,
        fill = SolidColor(androidx.compose.ui.graphics.Color.Black),
    )
}.build()

/** [fuente]: de dónde se lee (el respaldo del original si [guardado] no es null); [hayOriginal]: se puede revertir. */
@OptIn(UnstableApi::class)
@Composable
private fun EditorVideoCargado(
    medio: Medio,
    fuente: Uri,
    guardado: VideoGuardado?,
    hayOriginal: Boolean,
    alCerrar: (guardado: Boolean) -> Unit,
) {
    val contexto = LocalContext.current
    val densidad = LocalDensity.current
    val alcance = rememberCoroutineScope()

    var fps by remember(medio.id) { mutableFloatStateOf(Calc.FPS_RESPALDO) }
    LaunchedEffect(medio.id) {
        fps = Calc.fpsValido(withContext(Dispatchers.IO) { MiniaturasEditorVideo.leerFps(contexto, fuente) })
    }
    var edicion by remember(medio.id) { mutableStateOf(guardado?.edicion ?: EdicionVideo(medio.duracionMs.coerceAtLeast(1))) }
    // Punto de partida (el reabierto o el vacío): salir sin tocar nada no pregunta.
    var inicial by remember(medio.id) { mutableStateOf(edicion) }
    val modificada = edicion != inicial
    // Historial: se registra al terminar cada gesto o acción, no en cada paso de un arrastre.
    var historial by remember(medio.id) { mutableStateOf(PilaHistorial(edicion)) }
    var versionHistorial by remember { mutableIntStateOf(0) }
    fun registrar() { if (historial.registrar(edicion)) versionHistorial++ }
    fun aplicar(nueva: EdicionVideo) { edicion = nueva; registrar() }

    var cabezalMs by remember(medio.id) { mutableLongStateOf(0L) }
    var reproduciendo by remember { mutableStateOf(false) }
    var pestana by remember { mutableStateOf(PestanaVideo.RECORTAR) }
    var pestanaPreviaDeco by remember(medio.id) { mutableStateOf(PestanaVideo.RECORTAR) }
    var subpanel by remember { mutableStateOf<SubpanelTransformar?>(null) }
    var modoAngulo by remember(medio.id) { mutableStateOf(ModoAnguloVideo.ENDEREZAR) }
    var tonoActivo by remember(medio.id) { mutableStateOf(AjusteTono.BRILLO) }
    var modoDeco by remember(medio.id) { mutableStateOf(ModoDecoracion.DIBUJAR) }
    var herramientaDeco by remember(medio.id) { mutableStateOf(HerramientaDibujo.PLUMA) }
    var colorDeco by remember(medio.id) { mutableIntStateOf(COLORES_DECORACION[2]) }
    var grosorDeco by remember(medio.id) { mutableFloatStateOf(0.012f) }
    val pilaDibujo = remember(medio.id) { PilaDibujo() }
    var versionDibujo by remember(medio.id) { mutableIntStateOf(0) }
    var vista by remember(medio.id) { mutableStateOf(VistaTira()) }
    var videoTam by remember {
        mutableStateOf(
            guardado?.let { IntSize(it.ancho, it.alto) }
                ?: if (medio.orientacion % 180 != 0) IntSize(medio.alto, medio.ancho) else IntSize(medio.ancho, medio.alto),
        )
    }
    var dialogoSalir by remember { mutableStateOf(false) }
    var confirmarOriginal by remember { mutableStateOf(false) }
    var hojaTamano by remember { mutableStateOf(false) }
    val ratioPantalla = remember { ratioPantallaCompleta(contexto) }
    LaunchedEffect(videoTam) {
        if (edicion.proporcion != ProporcionRecorte.LIBRE) {
            val (w, h) = RecorteVideo.tamRotado(videoTam.width, videoTam.height, edicion.rotacion)
            val objetivo = ratioEfectivo(edicion.proporcion, edicion.vertical, ratioPantalla)
            val actual = if (w > 0 && h > 0 && edicion.recorte.alto > 0f) edicion.recorte.ancho * w / (edicion.recorte.alto * h) else 0f
            // Si el recorte ya tiene la proporción (p. ej. reabierto con sus parámetros) no se recentra.
            if (objetivo == null || abs(actual / objetivo - 1f) > 0.01f) {
                edicion = RecorteVideo.conProporcion(edicion, edicion.proporcion, edicion.vertical, ratioPantalla, videoTam.width, videoTam.height)
            }
        }
    }
    var exportacion by remember { mutableStateOf<Job?>(null) }
    // Falso mientras se escribe o restaura el original: eso no se corta a la mitad.
    var cancelable by remember { mutableStateOf(true) }
    var progreso by remember { mutableFloatStateOf(0f) }
    var audioElegido by remember(medio.id) { mutableStateOf<AudioSeleccionado?>(null) }
    val seleccionarAudio = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) alcance.launch {
            runCatching { withContext(Dispatchers.IO) { leerAudioSeleccionado(contexto, uri) } }
                .onSuccess {
                    audioElegido = it
                    aplicar(edicion.copy(modoAudio = ModoAudioVideo.REEMPLAZO, silenciar = false, audioReemplazoUri = uri.toString()))
                }
                .onFailure { Toast.makeText(contexto, "No se pudo abrir ese audio: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    val miniaturas = remember(medio.id) { MiniaturasEditorVideo(contexto.applicationContext, fuente) }
    DisposableEffect(miniaturas) { onDispose { miniaturas.close() } }
    var miniaturasFiltros by remember(medio.id) { mutableStateOf<Map<FiltroGalaxy, ImageBitmap>>(emptyMap()) }
    var bitmapsFiltros by remember(medio.id) { mutableStateOf<List<Bitmap>>(emptyList()) }
    DisposableEffect(medio.id) {
        onDispose { bitmapsFiltros.forEach { it.recycle() } }
    }
    LaunchedEffect(medio.id, pestana) {
        if (pestana == PestanaVideo.FILTROS && miniaturasFiltros.isEmpty()) {
            val cuadro = miniaturas.obtener(cabezalMs.coerceAtLeast(0L), false, 160)
            if (cuadro != null) {
                val generadas = withContext(Dispatchers.Default) { generarMiniaturasFiltrosVideo(cuadro) }
                bitmapsFiltros = generadas.values.toList()
                miniaturasFiltros = generadas.mapValues { it.value.asImageBitmap() }
            }
        }
    }

    val player = remember(medio.id) {
        ExoPlayer.Builder(contexto).build().apply {
            setSeekParameters(SeekParameters.EXACT)
            setVideoEffects(emptyList())
            setMediaItem(MediaItem.fromUri(fuente))
            prepare()
        }
    }
    val reproductorAudio = remember(medio.id, edicion.audioReemplazoUri) {
        edicion.audioReemplazoUri?.let { uri -> ExoPlayer.Builder(contexto).build().apply { setMediaItem(MediaItem.fromUri(uri)); prepare() } }
    }
    DisposableEffect(reproductorAudio) { onDispose { reproductorAudio?.release() } }
    DisposableEffect(player) {
        val oyente = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { reproduciendo = isPlaying }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY && player.duration > 0) {
                    val antes = edicion
                    edicion = Calc.conDuracion(edicion, player.duration, fps)
                    // La duración real no es un cambio del usuario: si aún no hay historial, es el nuevo punto de partida.
                    if (edicion != antes && !historial.puedeDeshacer && !historial.puedeRehacer) {
                        historial = PilaHistorial(edicion); versionHistorial++
                        inicial = edicion
                    }
                }
            }
            override fun onVideoSizeChanged(v: VideoSize) {
                if (v.width > 0 && v.height > 0) {
                    val w = (v.width * v.pixelWidthHeightRatio).roundToInt()
                    @Suppress("DEPRECATION") val girado = v.unappliedRotationDegrees % 180 != 0
                    videoTam = if (girado) IntSize(v.height, w) else IntSize(w, v.height)
                }
            }
        }
        player.addListener(oyente)
        onDispose { player.removeListener(oyente); player.release() }
    }
    // Vista previa con los mismos parámetros que la exportación.
    LaunchedEffect(edicion.velocidad) { player.setPlaybackSpeed(edicion.velocidad) }
    LaunchedEffect(pestana) {
        if (pestana == PestanaVideo.DECORACIONES) player.pause()
    }
    LaunchedEffect(edicion.decoraciones) {
        delay(350)
        registrar()
        if (edicion.decoraciones != pilaDibujo.actual && pilaDibujo.registrar(edicion.decoraciones)) {
            versionDibujo++
        }
    }
    LaunchedEffect(edicion.modoAudio, edicion.silenciar, edicion.volumen) {
        player.volume = if (edicion.silenciar || edicion.modoAudio != ModoAudioVideo.ORIGINAL) 0f else edicion.volumen / 100f
    }
    var efectosColorAplicados by remember(medio.id) { mutableStateOf(false) }
    LaunchedEffect(edicion.filtro, edicion.intensidadFiltro, edicion.tono) {
        val sinColor = edicion.tono.esIdentidad && (edicion.filtro == FiltroGalaxy.ORIGINAL || edicion.intensidadFiltro <= 0f)
        if (!efectosColorAplicados && sinColor) return@LaunchedEffect
        delay(80)
        val efectos = withContext(Dispatchers.Default) {
            ColorGalaxy.efectosVideo(edicion.filtro, edicion.intensidadFiltro, edicion.tono)
        }
        efectosColorAplicados = true
        player.setVideoEffects(efectos)
        if (!player.isPlaying && player.playbackState != Player.STATE_IDLE) {
            player.seekTo(player.currentPosition) // Media3 1.5 no tiene REDRAW: volver a buscar redibuja el cuadro
        }
    }
    // Mientras reproduce, el cabezal sigue al reproductor, la tira pasa de página con zoom y no se sale del tramo.
    LaunchedEffect(player) {
        while (true) {
            if (player.isPlaying) {
                val pos = player.currentPosition
                if (pos >= edicion.finMs) {
                    player.pause()
                    player.seekTo(edicion.inicioMs)
                    cabezalMs = edicion.inicioMs
                } else cabezalMs = pos
                if (vista.zoom > 1f) vista = TiraVideo.seguir(vista, cabezalMs, edicion.duracionMs)
                if (edicion.modoAudioEfectivo == ModoAudioVideo.REEMPLAZO && reproductorAudio != null) {
                    val objetivo = (pos - edicion.inicioMs).coerceAtLeast(0L)
                    if (kotlin.math.abs(reproductorAudio.currentPosition - objetivo) > 150L) reproductorAudio.seekTo(objetivo)
                    if (!reproductorAudio.isPlaying) reproductorAudio.play()
                }
            } else {
                reproductorAudio?.pause()
            }
            delay(16)
        }
    }

    fun irA(ms: Long) {
        cabezalMs = ms.coerceIn(0L, edicion.duracionMs)
        player.seekTo(cabezalMs)
    }

    fun alternarReproduccion() {
        if (player.isPlaying) { player.pause(); return }
        val frame = Calc.recorteMinimoMs(fps)
        if (cabezalMs < edicion.inicioMs || cabezalMs >= edicion.finMs - frame) irA(edicion.inicioMs)
        if (edicion.modoAudioEfectivo == ModoAudioVideo.REEMPLAZO) reproductorAudio?.seekTo((cabezalMs - edicion.inicioMs).coerceAtLeast(0L))
        player.play()
    }

    // Permiso de escritura MediaStore (Android 10 RecoverableSecurityException / Android 11+ createWriteRequest).
    var accionTrasPermiso by remember { mutableStateOf<(() -> Unit)?>(null) }
    val lanzadorPermiso = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val seguir = accionTrasPermiso
        accionTrasPermiso = null
        if (res.resultCode == Activity.RESULT_OK && seguir != null) seguir()
        else Toast.makeText(contexto, "Sin permiso para reemplazar el original", Toast.LENGTH_SHORT).show()
    }

    /** Pide al sistema permiso de escritura sobre el medio y, si lo dan, ejecuta [reintentar]. */
    fun pedirPermiso(e: SecurityException, esReintento: Boolean, reintentar: () -> Unit) {
        val sender = if (esReintento) null else when {
            Build.VERSION.SDK_INT >= 30 -> runCatching {
                MediaStore.createWriteRequest(contexto.contentResolver, listOf(medio.uri)).intentSender
            }.getOrNull()
            Build.VERSION.SDK_INT >= 29 && e is RecoverableSecurityException -> e.userAction.actionIntent.intentSender
            else -> null
        }
        if (sender != null) {
            accionTrasPermiso = reintentar
            runCatching { lanzadorPermiso.launch(IntentSenderRequest.Builder(sender).build()) }.onFailure {
                accionTrasPermiso = null
                Toast.makeText(contexto, "No se pudo pedir permiso de escritura", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(contexto, "Sin permiso para reemplazar el original", Toast.LENGTH_SHORT).show()
        }
    }

    /** El archivo cambió: fuera la versión vieja de las cachés antes de volver a la galería. */
    fun cerrarGuardado() {
        olvidarCacheMedio(contexto, medio.id, medio.uri)
        alCerrar(true)
    }

    /** Exporta desde [fuente] a un temporal y lo escribe sobre el original, con respaldo y parámetros. */
    fun guardarSobreOriginal(esReintento: Boolean = false) {
        player.pause()
        progreso = 0f
        cancelable = true
        exportacion = alcance.launch {
            val tmp = File(contexto.cacheDir, "editor_video_${medio.id}_${System.nanoTime()}.mp4")
            try {
                // Exportar tarda minutos: el permiso se comprueba antes (sin truncar); si falta, sube SecurityException.
                withContext(Dispatchers.IO) { contexto.contentResolver.openFileDescriptor(medio.uri, "rw")?.close() }
                ExportarEditorVideo.exportarA(contexto, fuente, edicion, videoTam.width to videoTam.height, tmp) { progreso = it }
                val parametros = ParametrosVideo.codificar(VideoGuardado(edicion, videoTam.width, videoTam.height))
                // Ya exportado, la escritura y el cierre no se cortan a la mitad.
                cancelable = false
                withContext(NonCancellable) {
                    val res = Ediciones.reemplazarLocal(contexto, medio.id, medio.uri, medio.mime, medio.nombre, tmp, parametros, desdeOriginal = guardado != null)
                    exportacion = null
                    if (res == "aplicada") {
                        cerrarGuardado()
                    } else {
                        val aviso = when (res) {
                            "cambiado" -> "El archivo cambió fuera de la app; guarda como copia"
                            "sin_respaldo" -> "Falta el respaldo del original; guarda como copia"
                            "danada" -> "No se pudo reemplazar; el original sigue a salvo en el respaldo"
                            "sin_permiso" -> "Sin permiso para reemplazar el original"
                            else -> "No se pudo guardar el reemplazo"
                        }
                        Toast.makeText(contexto, aviso, Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: SecurityException) {
                exportacion = null
                pedirPermiso(e, esReintento) { guardarSobreOriginal(esReintento = true) }
            } catch (e: CancellationException) {
                exportacion = null
                throw e
            } catch (e: Exception) {
                exportacion = null
                Toast.makeText(contexto, "No se pudo exportar: ${e.message ?: "error de audio o video"}", Toast.LENGTH_LONG).show()
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { tmp.delete() }
            }
        }
    }

    /** Vuelve a poner el original guardado y olvida la edición (sin copia `_editada`, como «Revertir» de Samsung). */
    fun revertirOriginal(esReintento: Boolean = false) {
        if (exportacion != null) return
        player.pause()
        progreso = 0f
        cancelable = false
        exportacion = alcance.launch {
            withContext(NonCancellable) {
                try {
                    val aviso = Ediciones.restaurar(contexto, medio.id, medio.uri, conservarEditada = false)
                    exportacion = null
                    Toast.makeText(contexto, aviso, Toast.LENGTH_SHORT).show()
                    if (!Ediciones.tieneRespaldo(contexto, medio.id)) cerrarGuardado()
                } catch (e: SecurityException) {
                    exportacion = null
                    pedirPermiso(e, esReintento) { revertirOriginal(esReintento = true) }
                } catch (e: Exception) {
                    exportacion = null
                    Toast.makeText(contexto, "No se pudo restaurar el original", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun guardarCopia() {
        if (exportacion != null || !edicion.conCambios) return
        player.pause()
        progreso = 0f
        cancelable = true
        exportacion = alcance.launch {
            try {
                ExportarEditorVideo.exportar(contexto, medio, edicion, videoTam.width to videoTam.height, fuente) { progreso = it }
                exportacion = null
                alCerrar(true)
            } catch (e: CancellationException) {
                exportacion = null
                throw e
            } catch (e: Exception) {
                exportacion = null
                Toast.makeText(contexto, "No se pudo exportar: ${e.message ?: "error de audio o video"}", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun guardar() {
        if (exportacion != null) return
        when {
            // Reabierto sobre el original y devuelto a la identidad: guardar es volver al original.
            guardado != null && !edicion.conCambios -> revertirOriginal()
            !edicion.conCambios -> Unit
            // Solo MP4 se sobrescribe: otro contenedor quedaría con bytes MP4 dentro.
            medio.mime != "video/mp4" || !Ediciones.reemplazoDisponible(medio.uri) -> {
                Toast.makeText(contexto, "Este formato se guarda como copia", Toast.LENGTH_SHORT).show()
                guardarCopia()
            }
            else -> guardarSobreOriginal()
        }
    }

    fun salirDeDecoraciones() {
        registrar()
        if (edicion.decoraciones != pilaDibujo.actual && pilaDibujo.registrar(edicion.decoraciones)) versionDibujo++
        pestana = pestanaPreviaDeco
    }

    fun intentarCerrar() {
        when {
            exportacion != null -> if (cancelable) exportacion?.cancel()
            hojaTamano -> hojaTamano = false
            dialogoSalir -> dialogoSalir = false
            confirmarOriginal -> confirmarOriginal = false
            pestana == PestanaVideo.DECORACIONES -> salirDeDecoraciones()
            subpanel != null -> subpanel = null
            modificada -> dialogoSalir = true
            else -> alCerrar(false)
        }
    }
    BackHandler(onBack = ::intentarCerrar)

    // Lecturas del historial ligadas a la versión para recomponer al cambiar.
    val puedeDeshacer = versionHistorial.let { historial.puedeDeshacer }
    val puedeRehacer = versionHistorial.let { historial.puedeRehacer }
    val puedeDeshacerDibujo = versionDibujo.let { pilaDibujo.puedeDeshacer }
    val puedeRehacerDibujo = versionDibujo.let { pilaDibujo.puedeRehacer }
    val (anchoRot, altoRot) = RecorteVideo.tamRotado(videoTam.width, videoTam.height, edicion.rotacion)

    Box(
        Modifier
            .fillMaxSize()
            .background(ColoresGalaxy.Fondo)
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
            .systemBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            if (pestana == PestanaVideo.DECORACIONES) {
                BarraSuperiorListoVideo(alListo = ::salirDeDecoraciones)
            } else {
                BarraSuperiorGalaxy(
                    puedeDeshacer = puedeDeshacer,
                    puedeRehacer = puedeRehacer,
                    hayCambios = edicion.conCambios || modificada,
                    alDeshacer = { historial.deshacer()?.let { edicion = it; versionHistorial++ } },
                    alRehacer = { historial.rehacer()?.let { edicion = it; versionHistorial++ } },
                    alRevertir = { aplicar(Calc.revertida(edicion)); audioElegido = null; vista = VistaTira() },
                    alOriginal = if (hayOriginal) ({ confirmarOriginal = true }) else null,
                    iconoOriginal = IconoOriginalVideo,
                    alGuardar = ::guardar,
                    opcionesMenu = listOf(
                        OpcionMenuGalaxy("Guardar como copia", habilitada = edicion.conCambios) { guardarCopia() },
                        OpcionMenuGalaxy("Tamaño y formato") { hojaTamano = true },
                    ),
                    habilitada = exportacion == null,
                )
            }

            // Video: caja del cuadro girado; dentro, la superficie con rotación, enderezado (con escala) y volteo.
            var caja by remember { mutableStateOf(IntSize.Zero) }
            Box(
                Modifier.weight(1f).fillMaxWidth().clipToBounds().onSizeChanged { caja = it },
                contentAlignment = Alignment.TopStart,
            ) {
                // Marco fijo y centrado: el cuadro completo se dibuja desplazado/escalado para que el recorte llene el centro.
                val marco = RecorteVideo.marcoVista(caja.width.toFloat(), caja.height.toFloat(), edicion.recorte, anchoRot, altoRot)
                if (marco.ancho > 0f && marco.alto > 0f) {
                    val k = EnderezadoVideo.escala(edicion.enderezado, marco.ancho, marco.alto)
                    val giro = edicion.rotacion + edicion.enderezado
                    val (wSup, hSup) = if (edicion.rotacion % 180 == 0) marco.ancho to marco.alto else marco.alto to marco.ancho
                    val persp = PerspectivaVideo.vistaPrevia(
                        edicion.perspectivaH,
                        edicion.perspectivaV,
                        marco.ancho,
                        marco.alto,
                        densidad.density,
                    )
                    Box(
                        Modifier
                            .colocarFijo(marco.x.roundToInt(), marco.y.roundToInt(), marco.ancho.roundToInt(), marco.alto.roundToInt())
                            .clipToBounds(),
                        contentAlignment = Alignment.Center,
                    ) {
                        // La capa externa aplica perspectiva en coordenadas ya orientadas de la vista; la interna rota/endereza/voltea.
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    rotationX = persp.rotationX
                                    rotationY = persp.rotationY
                                    scaleX = persp.scaleX
                                    scaleY = persp.scaleY
                                    cameraDistance = persp.cameraDistance
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            // TextureView (no SurfaceView): la superficie sí gira y escala con la capa gráfica.
                            AndroidView(
                                factory = { c -> TextureView(c).also { player.setVideoTextureView(it) } },
                                onRelease = { player.clearVideoTextureView(it) },
                                modifier = Modifier
                                    .requiredSize(with(densidad) { wSup.toDp() }, with(densidad) { hSup.toDp() })
                                    .graphicsLayer {
                                        // La capa escala y luego rota; volteo en la vista: H·R(g) = R(-g)·H.
                                        rotationZ = if (edicion.volteado) -giro else giro
                                        scaleX = if (edicion.volteado) -k else k
                                        scaleY = k
                                    },
                            )
                        }
                    }
                    val decoX = marco.x + edicion.recorte.izq * marco.ancho
                    val decoY = marco.y + edicion.recorte.arr * marco.alto
                    val decoW = (edicion.recorte.ancho * marco.ancho).coerceAtLeast(1f)
                    val decoH = (edicion.recorte.alto * marco.alto).coerceAtLeast(1f)
                    val pausaAlDibujar = if (pestana == PestanaVideo.DECORACIONES) {
                        Modifier.pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                if (player.isPlaying) player.pause()
                            }
                        }
                    } else Modifier
                    Box(
                        Modifier
                            .offset { IntOffset(decoX.roundToInt(), decoY.roundToInt()) }
                            .size(with(densidad) { decoW.toDp() }, with(densidad) { decoH.toDp() })
                            .clipToBounds()
                            .then(pausaAlDibujar),
                    ) {
                        CapaDecoraciones(
                            decoraciones = edicion.decoraciones,
                            alCambiar = { nuevaLista ->
                                val anterior = edicion.decoraciones
                                val soloTransformMovible = nuevaLista.size == anterior.size && nuevaLista.zip(anterior).all { (a, b) ->
                                    a.id == b.id && (
                                        (a is StickerDeco && b is StickerDeco && a.emoji == b.emoji) ||
                                            (a is TextoDeco && b is TextoDeco && a.texto == b.texto && a.color == b.color && a.conFondo == b.conFondo)
                                        )
                                }
                                edicion = Calc.conDecoraciones(edicion, nuevaLista)
                                if (!soloTransformMovible) {
                                    registrar()
                                    if (pilaDibujo.registrar(nuevaLista)) versionDibujo++
                                }
                            },
                            modo = if (pestana == PestanaVideo.DECORACIONES) modoDeco else null,
                            herramienta = herramientaDeco,
                            color = colorDeco,
                            grosor = grosorDeco,
                            fuenteMosaico = null,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                val ratio = if (edicion.proporcionOriginal) anchoRot.toFloat() / altoRot.coerceAtLeast(1)
                else ratioEfectivo(edicion.proporcion, edicion.vertical, ratioPantalla)
                MarcoRecorteVideo(
                    recorte = edicion.recorte,
                    marco = marco,
                    lienzoAncho = caja.width.toFloat(),
                    lienzoAlto = caja.height.toFloat(),
                    ratioN = RecorteVideo.ratioNormalizado(ratio, anchoRot, altoRot),
                    activo = pestana == PestanaVideo.TRANSFORMAR,
                    alCambiar = { edicion = edicion.copy(recorte = it) },
                    alSoltar = ::registrar,
                )
            }

            // Panel de la pestaña activa, encima de las pestañas.
            Column(
                Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val tramo = (edicion.finMs - edicion.inicioMs).coerceAtLeast(0L)
                val posicion = (cabezalMs - edicion.inicioMs).coerceIn(0L, tramo)
                when (pestana) {
                    PestanaVideo.RECORTAR -> {
                        PildoraReproduccionGalaxyV(reproduciendo, posicion, tramo, false, ::alternarReproduccion)
                        TiraRecorteGalaxy(
                            miniaturas = miniaturas,
                            edicion = edicion,
                            fps = fps,
                            vista = vista,
                            cabezalMs = { cabezalMs },
                            alVista = { vista = it },
                            alBuscar = { ms, final ->
                                player.pause()
                                irA(if (final) Calc.ajustarAFotograma(ms, fps, edicion.duracionMs) else ms)
                            },
                            alMoverAsa = { esInicio, ms ->
                                player.pause()
                                val ajustado = Calc.ajustarAFotograma(ms, fps, edicion.duracionMs)
                                edicion = if (esInicio) Calc.conInicio(edicion, ajustado, fps) else Calc.conFin(edicion, ajustado, fps)
                                player.seekTo(if (esInicio) edicion.inicioMs else edicion.finMs)
                            },
                            alSoltarAsa = { esInicio ->
                                registrar()
                                irA(if (esInicio) edicion.inicioMs else cabezalMs.coerceIn(edicion.inicioMs, edicion.finMs))
                            },
                            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp),
                        )
                    }
                    PestanaVideo.TRANSFORMAR -> {
                        PanelTransformarVideo(
                            e = edicion,
                            subpanel = subpanel,
                            modoAngulo = modoAngulo,
                            alModoAngulo = { modoAngulo = it },
                            alSubpanel = { subpanel = it },
                            alVoltear = { aplicar(Calc.volteada(edicion)) },
                            alRotar = { aplicar(Calc.rotada(edicion)) },
                            alProporcion = { o, vertical ->
                                aplicar(
                                    if (o == OpcionProporcionVideo.ORIGINAL) edicion.copy(
                                        proporcion = ProporcionRecorte.LIBRE, proporcionOriginal = true,
                                        vertical = false, recorte = RecorteNormalizado(),
                                    )
                                    else RecorteVideo.conProporcion(
                                        edicion, o.prop ?: ProporcionRecorte.LIBRE,
                                        // Otra proporción: orientación del video; la misma: la que eligió el interruptor.
                                        if (o == OpcionProporcionVideo.de(edicion)) vertical
                                        else RecorteVideo.verticalPorDefecto(videoTam.width, videoTam.height, edicion.rotacion),
                                        ratioPantalla, videoTam.width, videoTam.height,
                                    ).copy(proporcionOriginal = false),
                                )
                            },
                            alEnderezado = { edicion = Calc.conEnderezado(edicion, it) },
                            alPerspectivaH = { edicion = Calc.conPerspectivaH(edicion, it) },
                            alPerspectivaV = { edicion = Calc.conPerspectivaV(edicion, it) },
                            alSoltarAngulo = ::registrar,
                        )
                        Spacer(Modifier.height(12.dp))
                        PildoraReproduccionGalaxyV(reproduciendo, posicion, tramo, true, ::alternarReproduccion)
                    }
                    PestanaVideo.FILTROS -> {
                        PildoraReproduccionGalaxyV(reproduciendo, posicion, tramo, true, ::alternarReproduccion)
                        Spacer(Modifier.height(10.dp))
                        PanelFiltrosVideo(
                            filtroActual = edicion.filtro,
                            intensidad = edicion.intensidadFiltro,
                            miniaturas = miniaturasFiltros,
                            alElegir = { aplicar(Calc.conFiltro(edicion, it)) },
                            alCambiarIntensidad = { edicion = Calc.conIntensidadFiltro(edicion, it) },
                            alSoltarIntensidad = ::registrar,
                        )
                    }
                    PestanaVideo.TONO -> {
                        PildoraReproduccionGalaxyV(reproduciendo, posicion, tramo, true, ::alternarReproduccion)
                        Spacer(Modifier.height(10.dp))
                        PanelTonoVideo(
                            tono = edicion.tono,
                            activo = tonoActivo,
                            alElegir = { tonoActivo = it },
                            alCambiar = { edicion = Calc.conTono(edicion, tonoActivo, it) },
                            alSoltar = ::registrar,
                        )
                    }
                    PestanaVideo.DECORACIONES -> PanelDecoraciones(
                        modo = modoDeco,
                        alModo = { modoDeco = it },
                        herramienta = herramientaDeco,
                        alHerramienta = { herramientaDeco = it },
                        color = colorDeco,
                        alColor = { colorDeco = it },
                        grosor = grosorDeco,
                        alGrosor = { grosorDeco = it },
                        puedeDeshacer = puedeDeshacerDibujo,
                        puedeRehacer = puedeRehacerDibujo,
                        alDeshacer = {
                            pilaDibujo.deshacer()?.let { lista ->
                                versionDibujo++
                                aplicar(Calc.conDecoraciones(edicion, lista))
                            }
                        },
                        alRehacer = {
                            pilaDibujo.rehacer()?.let { lista ->
                                versionDibujo++
                                aplicar(Calc.conDecoraciones(edicion, lista))
                            }
                        },
                        alAgregarSticker = { emoji ->
                            val nueva = agregarDecoracion(
                                edicion.decoraciones,
                                StickerDeco(
                                    id = siguienteIdDecoracion(edicion.decoraciones),
                                    emoji = emoji,
                                    centro = Offset(0.5f, 0.5f),
                                ),
                            )
                            aplicar(Calc.conDecoraciones(edicion, nueva))
                            if (pilaDibujo.registrar(nueva)) versionDibujo++
                        },
                        alAgregarTexto = { texto ->
                            val nueva = agregarDecoracion(
                                edicion.decoraciones,
                                TextoDeco(
                                    id = siguienteIdDecoracion(edicion.decoraciones),
                                    texto = texto,
                                    color = colorDeco,
                                    conFondo = false,
                                    centro = Offset(0.5f, 0.5f),
                                ),
                            )
                            aplicar(Calc.conDecoraciones(edicion, nueva))
                            if (pilaDibujo.registrar(nueva)) versionDibujo++
                        },
                        conMosaico = false,
                    )
                    PestanaVideo.AUDIO -> {
                        PildoraReproduccionGalaxyV(reproduciendo, posicion, tramo, true, ::alternarReproduccion)
                        Spacer(Modifier.height(12.dp))
                        PanelAudioVideo(
                            e = edicion,
                            bandaSonora = audioElegido?.nombre?.takeIf { edicion.modoAudio == ModoAudioVideo.REEMPLAZO },
                            alSilenciar = {
                                val silenciar = !edicion.silenciar
                                aplicar(edicion.copy(silenciar = silenciar, modoAudio = if (silenciar) ModoAudioVideo.SILENCIO else ModoAudioVideo.ORIGINAL))
                            },
                            alVolumen = { v ->
                                edicion = Calc.conVolumen(edicion, v).let {
                                    if (it.silenciar) it.copy(silenciar = false, modoAudio = ModoAudioVideo.ORIGINAL) else it
                                }
                            },
                            alSoltarVolumen = ::registrar,
                            alAgregarBanda = { seleccionarAudio.launch("audio/*") },
                            alQuitarBanda = { aplicar(edicion.copy(modoAudio = ModoAudioVideo.ORIGINAL, audioReemplazoUri = null)) },
                        )
                    }
                }
            }

            BarraPestanasGalaxy(
                iconos = PestanaVideo.entries.map { it.icono to it.titulo },
                activa = pestana.ordinal,
                alElegir = { i ->
                    val nueva = PestanaVideo.entries[i]
                    if (pestana == PestanaVideo.DECORACIONES && nueva != PestanaVideo.DECORACIONES) {
                        registrar()
                        if (edicion.decoraciones != pilaDibujo.actual && pilaDibujo.registrar(edicion.decoraciones)) versionDibujo++
                    }
                    if (nueva == PestanaVideo.DECORACIONES && pestana != PestanaVideo.DECORACIONES) {
                        pestanaPreviaDeco = pestana
                    }
                    // Tocar Transformar otra vez vuelve de Proporción o Ajustar ángulo a la píldora.
                    subpanel = null
                    pestana = nueva
                },
            )
        }

        if (hojaTamano) {
            val (w, h) = RecorteVideo.dimensionesSalida(edicion, videoTam.width, videoTam.height)
            HojaTamanoFormatoVideo(
                salidaAncho = w,
                salidaAlto = h,
                ladoCorto = edicion.ladoCortoSalida,
                codec = edicion.codec,
                alElegir = { lado, codec -> aplicar(edicion.copy(ladoCortoSalida = lado, codec = codec)) },
                alListo = { hojaTamano = false },
            )
        }
        if (dialogoSalir) DialogoSalirGalaxy(
            alCancelar = { dialogoSalir = false },
            alDescartar = { dialogoSalir = false; alCerrar(false) },
            alGuardar = { dialogoSalir = false; guardar() },
        )
        if (confirmarOriginal) AlertDialog(
            onDismissRequest = { confirmarOriginal = false },
            title = { Text("¿Revertir al original?") },
            confirmButton = { TextButton(onClick = { confirmarOriginal = false; revertirOriginal() }) { Text("Revertir") } },
            dismissButton = { TextButton(onClick = { confirmarOriginal = false }) { Text("Cancelar") } },
        )

        if (exportacion != null) {
            Box(
                Modifier.fillMaxSize().background(Paleta.Velo).pointerInput(Unit) { awaitEachGesture { awaitFirstDown() } },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                    Text("Guardando… ${(progreso * 100).roundToInt()} %", color = Paleta.VisorTexto)
                    LinearProgressIndicator(progress = { progreso }, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp))
                    if (cancelable) Button(onClick = { exportacion?.cancel() }) { Text("Cancelar") }
                }
            }
        }
    }
}

private fun generarMiniaturasFiltrosVideo(cuadro: Bitmap): Map<FiltroGalaxy, Bitmap> {
    val lado = minOf(cuadro.width, cuadro.height).coerceAtLeast(1)
    val cx = (cuadro.width - lado) / 2
    val cy = (cuadro.height - lado) / 2
    val cuadrada = Bitmap.createBitmap(cuadro, cx, cy, lado, lado)
    val reducida = Bitmap.createScaledBitmap(cuadrada, 160, 160, true)
    if (cuadrada !== cuadro) cuadrada.recycle()
    val salida = LinkedHashMap<FiltroGalaxy, Bitmap>(FiltroGalaxy.entries.size)
    val tonoNeutro = TonoGalaxy()
    try {
        for (f in FiltroGalaxy.entries) {
            salida[f] = ColorGalaxy.aplicar(reducida, f, 1f, tonoNeutro)
        }
    } finally {
        if (reducida !== cuadro) reducida.recycle()
    }
    return salida
}
