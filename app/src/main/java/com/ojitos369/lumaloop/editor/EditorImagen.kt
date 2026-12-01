package com.ojitos369.lumaloop.editor

import android.app.Activity
import android.app.RecoverableSecurityException
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.ojitos369.lumaloop.editor.datos.Ediciones
import com.ojitos369.lumaloop.editor.datos.Medio
import com.ojitos369.lumaloop.editor.logica.EdicionGuardada
import com.ojitos369.lumaloop.editor.logica.ParametrosEdicion
import com.ojitos369.lumaloop.editor.logica.AjusteTono
import com.ojitos369.lumaloop.editor.logica.ColorGalaxy
import com.ojitos369.lumaloop.editor.logica.ColorPuntualImagen
import com.ojitos369.lumaloop.editor.logica.EdicionImagen
import com.ojitos369.lumaloop.editor.logica.FiltroGalaxy
import com.ojitos369.lumaloop.editor.logica.Marco
import com.ojitos369.lumaloop.editor.logica.PilaHistorial
import com.ojitos369.lumaloop.editor.logica.ProporcionRecorte
import com.ojitos369.lumaloop.editor.logica.RecorteNormalizado
import com.ojitos369.lumaloop.editor.logica.TransformacionImagen
import com.ojitos369.lumaloop.editor.logica.ajustarRecorteAProporcion
import com.ojitos369.lumaloop.editor.logica.TonoGalaxy
import com.ojitos369.lumaloop.editor.logica.conRecorteEdicion
import com.ojitos369.lumaloop.editor.logica.dimensionesRotadas
import com.ojitos369.lumaloop.editor.logica.orientacionVerticalPorDefecto
import com.ojitos369.lumaloop.editor.logica.marcoAjustado
import com.ojitos369.lumaloop.editor.logica.marcoVistaRecorte
import com.ojitos369.lumaloop.editor.logica.rotarEdicion90Horario
import com.ojitos369.lumaloop.editor.logica.voltearEdicionHorizontal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Pestañas del editor de foto, en el orden de One UI (sin Asistente de foto, fuera de alcance por ahora). */
private enum class PestanaEditor(val nombre: String, val icono: ImageVector) {
    TRANSFORMAR("Transformar", IconosGalaxy.Transformar),
    FILTROS("Filtros", IconosGalaxy.Filtros),
    TONO("Tono", IconosGalaxy.Tono),
    DECORACIONES("Decoraciones", IconosGalaxy.Decoraciones),
    HERRAMIENTAS("Herramientas", IconosGalaxy.Herramientas),
}

/** Vista del panel Transformar: píldora de acciones o una de sus tarjetas. */
private enum class PanelTransformar { PILDORA, PROPORCION, ANGULO }

/** Modos de Ajustar ángulo. */
private enum class ModoAngulo(val titulo: String, val icono: ImageVector) {
    ENDEREZAR("Enderezar", IconosGalaxy.Enderezar),
    PERSPECTIVA_H("Perspectiva horizontal", IconosGalaxy.PerspectivaH),
    PERSPECTIVA_V("Perspectiva vertical", IconosGalaxy.PerspectivaV),
}

/** Proporciones en el orden y con los nombres de Samsung. */
/** Icono «restaurar» (reloj con flecha) para volver al original. */
private val IconoOriginal: ImageVector = ImageVector.Builder("Original", 24.dp, 24.dp, 24f, 24f).apply {
    addPath(
        pathData = PathParser().parsePathString(
            "M13 3a9 9 0 0 0-9 9H1l3.89 3.89.07.14L9 12H6c0-3.87 3.13-7 7-7s7 3.13 7 7-3.13 7-7 7c-1.93 0-3.68-.79-4.94-2.06l-1.42 1.42A8.954 8.954 0 0 0 13 21a9 9 0 0 0 0-18zm-1 5v5l4.28 2.54.72-1.21-3.5-2.08V8H12z",
        ).toNodes(),
        pathFillType = PathFillType.NonZero,
        fill = SolidColor(Color.Black),
    )
}.build()

private val PROPORCIONES_GALAXY = listOf(
    ProporcionRecorte.ORIGINAL to "Original",
    ProporcionRecorte.LIBRE to "Personalizada",
    ProporcionRecorte.WALLPAPER to "Wallpaper",
    ProporcionRecorte.R_1_1 to "1:1",
    ProporcionRecorte.R_4_3 to "4:3",
    ProporcionRecorte.R_16_9 to "16:9",
)

/** Ajustes de Tono de Samsung con su icono (mismo orden y nombres que AjusteTono del contrato C1). */
private enum class TonoSamsung(val icono: ImageVector) {
    BALANCE_LUZ(IconosGalaxy.BalanceLuz),
    BRILLO(IconosGalaxy.Brillo),
    EXPOSICION(IconosGalaxy.Exposicion),
    CONTRASTE(IconosGalaxy.Contraste),
    REALCES(IconosGalaxy.Realces),
    SOMBRAS(IconosGalaxy.Sombras),
    SATURACION(IconosGalaxy.Saturacion),
    TINTE(IconosGalaxy.Tinte),
    TEMPERATURA(IconosGalaxy.Temperatura),
    NITIDEZ(IconosGalaxy.Nitidez),
    DEFINICION(IconosGalaxy.Definicion),
    ;

    val ajuste: AjusteTono get() = AjusteTono.valueOf(name)
    val etiqueta: String get() = ajuste.etiqueta
}

/** Rango de la regla de Color puntual (0..100) a tolerancia en grados de tono. */
private fun toleranciaDeRango(v: Float): Float = 8f + v.coerceIn(0f, 100f) * 0.72f
private fun rangoDeTolerancia(t: Float): Float = ((t - 8f) / 0.72f).coerceIn(0f, 100f)

/**
 * Editor de imagen con la apariencia y el uso de la Galería de Samsung Galaxy (One UI).
 * Mantiene la edición como estado inmutable de parámetros y renderiza sobre vista previa reducida o sobre el
 * original (acotado con `inSampleSize` a ~24 MP) al guardar.
 */
@Composable
fun EditorImagen(medio: Medio, alCerrar: (guardado: Boolean) -> Unit) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()

    // Barras del sistema claras sobre fondo negro.
    val vista = LocalView.current
    DisposableEffect(Unit) {
        val ventana = (contexto as? Activity)?.window
        val control = ventana?.let { WindowCompat.getInsetsController(it, vista) }
        val previoStatus = control?.isAppearanceLightStatusBars
        val previoNav = control?.isAppearanceLightNavigationBars
        control?.isAppearanceLightStatusBars = false
        control?.isAppearanceLightNavigationBars = false
        onDispose {
            if (previoStatus != null) control.isAppearanceLightStatusBars = previoStatus
            if (previoNav != null) control.isAppearanceLightNavigationBars = previoNav
        }
    }

    var base by remember(medio.id) { mutableStateOf<Bitmap?>(null) }
    var falloCarga by remember(medio.id) { mutableStateOf(false) }
    var miniaturas by remember(medio.id) { mutableStateOf<Map<FiltroGalaxy, Bitmap>>(emptyMap()) }
    // Edición previa hecha en el editor: se reabre sobre el original guardado con sus parámetros (como Samsung).
    var guardada by remember(medio.id) { mutableStateOf<Pair<File, EdicionGuardada>?>(null) }
    // Hay original guardado (de esta app o de una edición de la AI): se puede revertir a él.
    var hayOriginal by remember(medio.id) { mutableStateOf(false) }
    var confirmarOriginal by remember(medio.id) { mutableStateOf(false) }

    LaunchedEffect(medio.id) {
        val previa = Ediciones.edicionGuardada(contexto, medio.id, medio.uri)
            ?.let { (f, json) -> ParametrosEdicion.decodificar(json)?.let { f to it } }
        hayOriginal = Ediciones.tieneRespaldo(contexto, medio.id)
        var cargada = previa?.let { cargarVistaPrevia(contexto, medio, it.first) }
        // Si el original no se pudo abrir, se edita el archivo actual como antes.
        guardada = previa.takeIf { cargada != null }
        if (cargada == null) cargada = cargarVistaPrevia(contexto, medio)
        base = cargada
        falloCarga = cargada == null
        if (cargada != null) {
            miniaturas = generarMiniaturasFiltros(cargada)
        }
    }

    DisposableEffect(medio.id) {
        onDispose {
            miniaturas.values.forEach { it.recycle() }
            base?.recycle()
        }
    }

    val baseAncho = base?.width ?: 0
    val baseAlto = base?.height ?: 0
    val verticalInicial = base == null || baseAlto >= baseAncho
    val estadoInicial = remember(medio.id, baseAncho, baseAlto) {
        EdicionImagen(transformacion = TransformacionImagen(vertical = verticalInicial))
    }
    // Estado con el que abre el editor: el de la edición previa (sobre el original) o la identidad.
    val estadoCargado = remember(medio.id, baseAncho, baseAlto, guardada) { guardada?.second?.edicion ?: estadoInicial }
    val escalaCargada = guardada?.second?.escala ?: 1f
    val pila = remember(medio.id, baseAncho, baseAlto, guardada) { PilaHistorial(estadoCargado) }
    var vistaEstado by remember(medio.id, baseAncho, baseAlto, guardada) { mutableStateOf(estadoCargado) }
    val metricasPantalla = contexto.resources.displayMetrics
    val ratioPantalla = maxOf(metricasPantalla.widthPixels, metricasPantalla.heightPixels).toFloat() /
        minOf(metricasPantalla.widthPixels, metricasPantalla.heightPixels).coerceAtLeast(1)
    var versionHistorial by remember(medio.id) { mutableIntStateOf(0) }
    var pestana by remember(medio.id) { mutableStateOf(PestanaEditor.TRANSFORMAR) }
    var panelTransformar by remember(medio.id) { mutableStateOf(PanelTransformar.PILDORA) }
    var modoAngulo by remember(medio.id) { mutableStateOf(ModoAngulo.ENDEREZAR) }
    // Samsung abre Tono en Balance de luz.
    var tonoActivo by remember(medio.id) { mutableStateOf(TonoSamsung.BALANCE_LUZ) }
    // Auto: tono calculado y el tono previo para poder quitarlo al tocar otra vez.
    var tonoAuto by remember(medio.id) { mutableStateOf<TonoGalaxy?>(null) }
    var tonoAntesDeAuto by remember(medio.id) { mutableStateOf(TonoGalaxy()) }
    var colorPuntualAbierto by remember(medio.id) { mutableStateOf(false) }
    var modoDeco by remember(medio.id) { mutableStateOf(ModoDecoracion.DIBUJAR) }
    var herramientaDeco by remember(medio.id) { mutableStateOf(HerramientaDibujo.PLUMA) }
    var colorDibujo by remember(medio.id) { mutableIntStateOf(COLORES_DECORACION[2]) }
    var grosorDibujo by remember(medio.id) { mutableFloatStateOf(0.012f) }
    // Deshacer/rehacer propio del panel Dibujar; el general (barra superior) también incluye las decoraciones.
    var pilaDibujo by remember(medio.id) { mutableStateOf(PilaDibujo()) }
    var versionDibujo by remember(medio.id) { mutableIntStateOf(0) }
    var trabajoDeco by remember(medio.id) { mutableStateOf<Job?>(null) }
    var escalaSalida by remember(medio.id, guardada) { mutableFloatStateOf(escalaCargada) }
    var verTamano by remember { mutableStateOf(false) }
    var comparando by remember { mutableStateOf(false) }
    var guardando by remember { mutableStateOf(false) }
    var confirmarSalir by remember { mutableStateOf(false) }

    val hayCambios = if (guardada != null) vistaEstado != estadoCargado || abs(escalaSalida - escalaCargada) > 1e-3f
    else vistaEstado.hayCambios || escalaSalida < 0.999f

    fun aplicarYRegistrar(nuevo: EdicionImagen) {
        vistaEstado = nuevo
        if (pila.registrar(nuevo)) versionHistorial++
    }

    fun confirmarArrastre() {
        if (pila.registrar(vistaEstado)) versionHistorial++
    }

    /** Registra en ambas pilas las decoraciones pendientes (los gestos de la capa llegan muchas veces por segundo). */
    fun confirmarDecoraciones() {
        trabajoDeco?.cancel()
        trabajoDeco = null
        val previas = pila.actual.decoraciones
        if (previas == vistaEstado.decoraciones) return
        if (pilaDibujo.actual != previas) pilaDibujo = PilaDibujo(previas)
        pilaDibujo.registrar(vistaEstado.decoraciones)
        versionDibujo++
        confirmarArrastre()
    }

    fun cambiarDecoraciones(lista: List<Decoracion>) {
        vistaEstado = vistaEstado.copy(decoraciones = lista)
        trabajoDeco?.cancel()
        trabajoDeco = alcance.launch {
            delay(300)
            confirmarDecoraciones()
        }
    }

    fun deshacerDibujo() {
        confirmarDecoraciones()
        if (pilaDibujo.actual != vistaEstado.decoraciones) return
        pilaDibujo.deshacer()?.let { aplicarYRegistrar(vistaEstado.copy(decoraciones = it)); versionDibujo++ }
    }

    fun rehacerDibujo() {
        confirmarDecoraciones()
        if (pilaDibujo.actual != vistaEstado.decoraciones) return
        pilaDibujo.rehacer()?.let { aplicarYRegistrar(vistaEstado.copy(decoraciones = it)); versionDibujo++ }
    }

    fun deshacer() {
        confirmarDecoraciones()
        pila.deshacer()?.let {
            vistaEstado = it
            versionHistorial++
        }
    }

    fun rehacer() {
        confirmarDecoraciones()
        pila.rehacer()?.let {
            vistaEstado = it
            versionHistorial++
        }
    }

    fun revertir() {
        escalaSalida = 1f
        confirmarDecoraciones()
        tonoAuto = null
        colorPuntualAbierto = false
        if (vistaEstado != estadoInicial) aplicarYRegistrar(estadoInicial)
    }

    fun intentarCerrar() {
        if (guardando) return
        when {
            verTamano -> verTamano = false
            confirmarSalir -> confirmarSalir = false
            pestana == PestanaEditor.TRANSFORMAR && panelTransformar != PanelTransformar.PILDORA ->
                panelTransformar = PanelTransformar.PILDORA
            pestana == PestanaEditor.HERRAMIENTAS && colorPuntualAbierto -> colorPuntualAbierto = false
            hayCambios -> confirmarSalir = true
            else -> alCerrar(false)
        }
    }

    BackHandler(onBack = ::intentarCerrar)

    // Permiso de escritura MediaStore (Android 10 RecoverableSecurityException / Android 11+ createWriteRequest).
    var accionTrasPermiso by remember { mutableStateOf<(() -> Unit)?>(null) }
    val lanzadorPermiso = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val seguir = accionTrasPermiso
        accionTrasPermiso = null
        if (res.resultCode == Activity.RESULT_OK && seguir != null) {
            seguir()
        } else {
            guardando = false
            Toast.makeText(contexto, "Sin permiso para reemplazar el original", Toast.LENGTH_SHORT).show()
        }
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
            runCatching {
                lanzadorPermiso.launch(IntentSenderRequest.Builder(sender).build())
            }.onFailure {
                accionTrasPermiso = null
                guardando = false
                Toast.makeText(contexto, "No se pudo pedir permiso de escritura", Toast.LENGTH_SHORT).show()
            }
        } else {
            guardando = false
            Toast.makeText(contexto, "Sin permiso para reemplazar el original", Toast.LENGTH_SHORT).show()
        }
    }

    /** El archivo cambió: fuera la versión vieja de las cachés de imágenes antes de volver a la galería. */
    fun cerrarGuardado() {
        olvidarCacheMedio(contexto, medio.id, medio.uri)
        alCerrar(true)
    }

    fun ejecutarReemplazo(esReintento: Boolean = false) {
        guardando = true
        alcance.launch {
            try {
                val res = guardarReemplazando(contexto, medio, vistaEstado, escalaSalida, guardada?.first)
                guardando = false
                if (res == "aplicada") {
                    cerrarGuardado()
                } else {
                    val aviso = when (res) {
                        "formato_no_soportado" -> "Este formato solo permite guardar como copia"
                        "muy_grande" -> "La foto es muy grande para reemplazarla sin perder resolución; guarda como copia"
                        "cambiado" -> "El archivo cambió fuera de la app; guarda como copia"
                        "sin_respaldo" -> "Falta el respaldo del original; guarda como copia"
                        "danada" -> "No se pudo reemplazar; el original sigue a salvo en el respaldo"
                        "sin_permiso" -> "Sin permiso para reemplazar el original"
                        else -> "No se pudo guardar el reemplazo"
                    }
                    Toast.makeText(contexto, aviso, Toast.LENGTH_LONG).show()
                }
            } catch (e: SecurityException) {
                pedirPermiso(e, esReintento) { ejecutarReemplazo(esReintento = true) }
            } catch (_: Throwable) {
                guardando = false
                Toast.makeText(contexto, "Error al guardar la imagen", Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Vuelve a poner el original guardado y olvida la edición (sin copia `_editada`, como «Revertir» de Samsung). */
    fun ejecutarRevertirOriginal(esReintento: Boolean = false) {
        guardando = true
        alcance.launch {
            try {
                val aviso = Ediciones.restaurar(contexto, medio.id, medio.uri, conservarEditada = false)
                guardando = false
                Toast.makeText(contexto, aviso, Toast.LENGTH_SHORT).show()
                if (!Ediciones.tieneRespaldo(contexto, medio.id)) cerrarGuardado()
            } catch (e: SecurityException) {
                pedirPermiso(e, esReintento) { ejecutarRevertirOriginal(esReintento = true) }
            } catch (_: Throwable) {
                guardando = false
                Toast.makeText(contexto, "No se pudo restaurar el original", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun ejecutarCopia() {
        confirmarDecoraciones()
        guardando = true
        alcance.launch {
            val ok = runCatching { guardarComoCopia(contexto, medio, vistaEstado, escalaSalida, guardada?.first) }.getOrDefault(false)
            guardando = false
            if (ok) {
                alCerrar(true)
            } else {
                Toast.makeText(contexto, "No se pudo guardar la copia", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun guardar() {
        if (guardando) return
        confirmarDecoraciones()
        // Reabierta sobre el original y devuelta a la identidad: guardar es volver al original.
        if (guardada != null && !vistaEstado.hayCambios && escalaSalida >= 0.999f) {
            ejecutarRevertirOriginal()
            return
        }
        if (formatoDeReemplazo(medio.mime) != null && Ediciones.reemplazoDisponible(medio.uri)) {
            ejecutarReemplazo(esReintento = false)
        } else {
            Toast.makeText(contexto, "Este formato se guarda como copia", Toast.LENGTH_SHORT).show()
            ejecutarCopia()
        }
    }

    // Lectura explícita de versionHistorial para que Compose reevalúe puedeDeshacer/puedeRehacer.
    val puedeDeshacer = versionHistorial >= 0 && pila.puedeDeshacer
    val puedeRehacer = versionHistorial >= 0 && pila.puedeRehacer

    Box(
        Modifier
            .fillMaxSize()
            .background(ColoresGalaxy.Fondo)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            BarraSuperiorGalaxy(
                puedeDeshacer = puedeDeshacer,
                puedeRehacer = puedeRehacer,
                hayCambios = hayCambios,
                alDeshacer = ::deshacer,
                alRehacer = ::rehacer,
                alRevertir = ::revertir,
                alOriginal = if (hayOriginal && base != null) ({ confirmarOriginal = true }) else null,
                iconoOriginal = IconoOriginal,
                alGuardar = ::guardar,
                opcionesMenu = listOf(
                    OpcionMenuGalaxy("Guardar como copia", habilitada = hayCambios) { ejecutarCopia() },
                    OpcionMenuGalaxy("Tamaño y formato") { verTamano = true },
                ),
                habilitada = !guardando && base != null,
            )

            // Mantener pulsada la imagen en Filtros, Tono y Herramientas muestra el original (como One UI).
            val compararMod = if (
                vistaEstado.hayColor && !colorPuntualAbierto &&
                pestana in setOf(PestanaEditor.FILTROS, PestanaEditor.TONO, PestanaEditor.HERRAMIENTAS)
            ) {
                Modifier.pointerInput(pestana) {
                    detectTapGestures(onPress = {
                        comparando = true
                        tryAwaitRelease()
                        comparando = false
                    })
                }
            } else Modifier

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = if (pestana == PestanaEditor.TRANSFORMAR) 20.dp else 0.dp, vertical = 12.dp)
                    .then(compararMod),
                contentAlignment = Alignment.Center,
            ) {
                val b = base
                when {
                    b != null -> VistaPreviaEditor(
                        base = b,
                        edicion = vistaEstado,
                        ratioPantalla = ratioPantalla,
                        pestana = pestana,
                        comparando = comparando,
                        modoDeco = modoDeco,
                        herramientaDeco = herramientaDeco,
                        colorDibujo = colorDibujo,
                        grosorDibujo = grosorDibujo,
                        eligiendoColorPuntual = pestana == PestanaEditor.HERRAMIENTAS && colorPuntualAbierto,
                        alCambiarRecorte = { nuevo ->
                            val (wRot, hRot) = dimensionesRotadas(b.width, b.height, vistaEstado.transformacion.rotacion90)
                            vistaEstado = conRecorteEdicion(vistaEstado, nuevo, wRot, hRot)
                        },
                        alSoltarRecorte = ::confirmarArrastre,
                        alCambiarDecoraciones = ::cambiarDecoraciones,
                        alElegirColorPuntual = { tono ->
                            val tol = vistaEstado.colorPuntual?.tolerancia ?: ColorPuntualImagen.TOLERANCIA_COLOR_PUNTUAL
                            aplicarYRegistrar(vistaEstado.copy(colorPuntual = ColorPuntualImagen(tono, tol)))
                        },
                    )
                    falloCarga -> Text("No se pudo abrir la imagen.", color = ColoresGalaxy.Texto)
                    else -> CircularProgressIndicator(color = ColoresGalaxy.Amarillo)
                }
            }

            // Panel de la pestaña activa.
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 132.dp)
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                val t = vistaEstado.transformacion
                when (pestana) {
                    PestanaEditor.TRANSFORMAR -> when (panelTransformar) {
                        PanelTransformar.PILDORA -> PildoraIconos(
                            listOf(
                                ItemPildora(IconosGalaxy.Voltear, "Voltear", habilitado = base != null) {
                                    aplicarYRegistrar(voltearEdicionHorizontal(vistaEstado))
                                },
                                ItemPildora(IconosGalaxy.Rotar, "Rotar", habilitado = base != null) {
                                    aplicarYRegistrar(rotarEdicion90Horario(vistaEstado))
                                },
                                ItemPildora(IconosGalaxy.Proporcion, "Proporción", habilitado = base != null) {
                                    panelTransformar = PanelTransformar.PROPORCION
                                },
                                ItemPildora(IconosGalaxy.AjustarAngulo, "Ajustar ángulo", habilitado = base != null) {
                                    panelTransformar = PanelTransformar.ANGULO
                                },
                            ),
                            modifier = Modifier.padding(bottom = 8.dp),
                        )

                        PanelTransformar.PROPORCION -> TarjetaProporcion(
                            proporcion = t.proporcion,
                            vertical = t.vertical,
                            alCambiarVertical = { vertical ->
                                val b = base ?: return@TarjetaProporcion
                                if (t.vertical == vertical) return@TarjetaProporcion
                                val fija = t.proporcion != ProporcionRecorte.LIBRE && t.proporcion != ProporcionRecorte.ORIGINAL
                                val recorte = if (fija) {
                                    val (wRot, hRot) = dimensionesRotadas(b.width, b.height, t.rotacion90)
                                    ajustarRecorteAProporcion(t.recorte, t.proporcion, wRot, hRot, vertical, ratioPantalla)
                                } else t.recorte
                                val (wR, hR) = dimensionesRotadas(b.width, b.height, t.rotacion90)
                                aplicarYRegistrar(conRecorteEdicion(vistaEstado, recorte, wR, hR) { it.copy(vertical = vertical) })
                            },
                            alElegir = { prop ->
                                val b = base ?: return@TarjetaProporcion
                                val (wRot, hRot) = dimensionesRotadas(b.width, b.height, t.rotacion90)
                                // Orientación por defecto según el cuadro actual (tras giros); el usuario puede alternarla después.
                                val vert = orientacionVerticalPorDefecto(wRot, hRot)
                                val nuevoRecorte = ajustarRecorteAProporcion(t.recorte, prop, wRot, hRot, vert, ratioPantalla)
                                aplicarYRegistrar(conRecorteEdicion(vistaEstado, nuevoRecorte, wRot, hRot) { it.copy(proporcion = prop, vertical = vert) })
                            },
                        )

                        PanelTransformar.ANGULO -> TarjetaAngulo(
                            modo = modoAngulo,
                            transformacion = t,
                            alModo = { modoAngulo = it },
                            alCambiar = { v ->
                                vistaEstado = vistaEstado.copy(
                                    transformacion = when (modoAngulo) {
                                        ModoAngulo.ENDEREZAR -> t.copy(enderezadoGrados = v)
                                        ModoAngulo.PERSPECTIVA_H -> t.copy(perspectivaH = v)
                                        ModoAngulo.PERSPECTIVA_V -> t.copy(perspectivaV = v)
                                    },
                                )
                            },
                            alSoltar = ::confirmarArrastre,
                        )
                    }

                    PestanaEditor.FILTROS -> PanelFiltros(
                        filtroActual = vistaEstado.filtro,
                        intensidad = vistaEstado.intensidadFiltro,
                        miniaturas = miniaturas,
                        alElegir = { f ->
                            val nuevaInt = if (f == FiltroGalaxy.ORIGINAL || vistaEstado.filtro == FiltroGalaxy.ORIGINAL) 1f else vistaEstado.intensidadFiltro
                            aplicarYRegistrar(vistaEstado.copy(filtro = f, intensidadFiltro = nuevaInt))
                        },
                        alCambiarIntensidad = { i -> vistaEstado = vistaEstado.copy(intensidadFiltro = i) },
                        alSoltarIntensidad = ::confirmarArrastre,
                    )

                    PestanaEditor.TONO -> PanelTono(
                        tono = vistaEstado.tono,
                        activo = tonoActivo,
                        autoActivo = tonoAuto != null && vistaEstado.tono == tonoAuto,
                        alAuto = {
                            val actual = tonoAuto
                            if (actual != null && vistaEstado.tono == actual) {
                                tonoAuto = null
                                aplicarYRegistrar(vistaEstado.copy(tono = tonoAntesDeAuto))
                            } else {
                                val b = base
                                if (b != null) {
                                    val previo = vistaEstado.tono
                                    alcance.launch {
                                        val auto = withContext(Dispatchers.Default) { ColorGalaxy.tonoAutomatico(b) }
                                        tonoAntesDeAuto = previo
                                        tonoAuto = auto
                                        aplicarYRegistrar(vistaEstado.copy(tono = auto))
                                    }
                                }
                            }
                        },
                        alElegir = { tonoActivo = it },
                        alCambiar = { v -> vistaEstado = vistaEstado.copy(tono = vistaEstado.tono.con(tonoActivo.ajuste, v.roundToInt())) },
                        alSoltar = ::confirmarArrastre,
                    )

                    PestanaEditor.DECORACIONES -> {
                        // Lectura explícita de versionDibujo para reevaluar la pila del dibujo.
                        val sincronizada = versionDibujo >= 0 && pilaDibujo.actual == vistaEstado.decoraciones
                        PanelDecoraciones(
                            modo = modoDeco,
                            alModo = { modoDeco = it },
                            herramienta = herramientaDeco,
                            alHerramienta = { herramientaDeco = it },
                            color = colorDibujo,
                            alColor = { colorDibujo = it },
                            grosor = grosorDibujo,
                            alGrosor = { grosorDibujo = it },
                            puedeDeshacer = sincronizada && pilaDibujo.puedeDeshacer,
                            puedeRehacer = sincronizada && pilaDibujo.puedeRehacer,
                            alDeshacer = ::deshacerDibujo,
                            alRehacer = ::rehacerDibujo,
                            alAgregarSticker = { emoji ->
                                confirmarDecoraciones()
                                val lista = vistaEstado.decoraciones
                                val nuevo = StickerDeco(siguienteIdDecoracion(lista), emoji, Offset(0.5f, 0.5f))
                                cambiarDecoraciones(agregarDecoracion(lista, nuevo))
                                confirmarDecoraciones()
                            },
                            alAgregarTexto = { texto ->
                                val limpio = texto.trim()
                                if (limpio.isNotEmpty()) {
                                    confirmarDecoraciones()
                                    val lista = vistaEstado.decoraciones
                                    val nuevo = TextoDeco(siguienteIdDecoracion(lista), limpio, colorDibujo, false, Offset(0.5f, 0.5f))
                                    cambiarDecoraciones(agregarDecoracion(lista, nuevo))
                                    confirmarDecoraciones()
                                }
                            },
                            conMosaico = true,
                        )
                    }

                    PestanaEditor.HERRAMIENTAS -> if (colorPuntualAbierto) {
                        TarjetaColorPuntual(
                            colorPuntual = vistaEstado.colorPuntual,
                            alCambiarRango = { v ->
                                val cp = vistaEstado.colorPuntual
                                if (cp != null) vistaEstado = vistaEstado.copy(colorPuntual = cp.copy(tolerancia = toleranciaDeRango(v)))
                            },
                            alSoltar = ::confirmarArrastre,
                            alQuitar = { aplicarYRegistrar(vistaEstado.copy(colorPuntual = null)) },
                            alListo = { colorPuntualAbierto = false },
                        )
                    } else {
                        PanelHerramientas(activo = vistaEstado.colorPuntual != null, alColorPuntual = { colorPuntualAbierto = true })
                    }                }
            }

            BarraPestanasGalaxy(
                iconos = PestanaEditor.entries.map { it.icono to it.nombre },
                activa = pestana.ordinal,
                alElegir = { i ->
                    val nueva = PestanaEditor.entries[i]
                    // Tocar Transformar otra vez regresa a la píldora (como One UI).
                    if (nueva == PestanaEditor.TRANSFORMAR) panelTransformar = PanelTransformar.PILDORA
                    if (nueva == PestanaEditor.HERRAMIENTAS) colorPuntualAbierto = false
                    if (pestana == PestanaEditor.DECORACIONES) confirmarDecoraciones()
                    pestana = nueva
                },
            )
        }

        if (verTamano) {
            HojaTamanoFormato(
                anchoOriginal = if (medio.ancho > 0) medio.ancho else baseAncho,
                altoOriginal = if (medio.alto > 0) medio.alto else baseAlto,
                mime = medio.mime,
                escala = escalaSalida,
                alElegir = { escalaSalida = it; verTamano = false },
                alCerrar = { verTamano = false },
            )
        }

        if (confirmarOriginal) {
            AlertDialog(
                onDismissRequest = { confirmarOriginal = false },
                title = { Text("¿Revertir al original?") },
                confirmButton = {
                    TextButton(onClick = { confirmarOriginal = false; ejecutarRevertirOriginal() }) { Text("Revertir") }
                },
                dismissButton = { TextButton(onClick = { confirmarOriginal = false }) { Text("Cancelar") } },
            )
        }

        if (confirmarSalir) {
            DialogoSalirGalaxy(
                alCancelar = { confirmarSalir = false },
                alDescartar = { confirmarSalir = false; alCerrar(false) },
                alGuardar = { confirmarSalir = false; guardar() },
            )
        }

        if (guardando) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(color = ColoresGalaxy.Amarillo)
                    Text("Guardando imagen…", color = ColoresGalaxy.Texto, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun VistaPreviaEditor(
    base: Bitmap,
    edicion: EdicionImagen,
    ratioPantalla: Float,
    pestana: PestanaEditor,
    comparando: Boolean,
    modoDeco: ModoDecoracion,
    herramientaDeco: HerramientaDibujo,
    colorDibujo: Int,
    grosorDibujo: Float,
    eligiendoColorPuntual: Boolean,
    alCambiarRecorte: (RecorteNormalizado) -> Unit,
    alSoltarRecorte: () -> Unit,
    alCambiarDecoraciones: (List<Decoracion>) -> Unit,
    alElegirColorPuntual: (Float) -> Unit,
) {
    if (comparando) {
        Image(
            bitmap = remember(base) { base.asImageBitmap() },
            contentDescription = "Original",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        return
    }

    val modoRecorte = pestana == PestanaEditor.TRANSFORMAR
    val t = edicion.transformacion

    // Bitmap geométrico sin color ni decoraciones: solo se recalcula al rotar, voltear, enderezar, cambiar perspectiva o recorte.
    val bmpGeometrica = remember(
        base,
        modoRecorte,
        t.rotacionNormalizada,
        t.volteoHorizontal,
        t.enderezadoGrados,
        t.perspectivaH,
        t.perspectivaV,
        if (modoRecorte) RecorteNormalizado() else t.recorte,
    ) {
        renderizarEdicion(
            base = base,
            edicion = edicion,
            incluirRecorte = !modoRecorte,
            incluirColor = false,
            incluirDecoraciones = false,
        )
    }

    // Color (ColorGalaxy por píxel) en segundo plano con debounce de 40 ms: la regla nunca espera al cálculo.
    // Mientras llega el nuevo resultado se sigue mostrando el anterior.
    val claveColor = EdicionImagen(
        filtro = edicion.filtro,
        intensidadFiltro = edicion.intensidadFiltro,
        tono = edicion.tono,
        colorPuntual = edicion.colorPuntual,
    )
    var bmpColor by remember(bmpGeometrica) { mutableStateOf<Pair<EdicionImagen, Bitmap>?>(null) }
    LaunchedEffect(bmpGeometrica, claveColor) {
        if (!claveColor.hayColor) {
            bmpColor = null
            return@LaunchedEffect
        }
        if (bmpColor?.first == claveColor) return@LaunchedEffect
        delay(40)
        val listo = withContext(Dispatchers.Default) { aplicarColorEdicion(bmpGeometrica, claveColor) }
        bmpColor = claveColor to listo
    }
    val bmpMostrado = if (claveColor.hayColor) bmpColor?.second ?: bmpGeometrica else bmpGeometrica

    var lienzo by remember { mutableStateOf(IntSize.Zero) }
    val densidad = LocalDensity.current
    val elegirColor by rememberUpdatedState(alElegirColorPuntual)

    // Recorte: el marco queda fijo y centrado y la imagen se dibuja detrás de él (la vista sigue al recorte;
    // mientras se arrastra un asidero se congela y al soltar se recentra).
    var vistaCongelada by remember { mutableStateOf<RecorteNormalizado?>(null) }
    val vistaRecorte = vistaCongelada ?: t.recorte
    val marco: Marco = if (modoRecorte) {
        marcoVistaRecorte(lienzo.width.toFloat(), lienzo.height.toFloat(), vistaRecorte, bmpMostrado.width, bmpMostrado.height)
    } else marcoAjustado(lienzo.width.toFloat(), lienzo.height.toFloat(), bmpMostrado.width, bmpMostrado.height)
    // El toque para Color puntual va en el contenedor: lo recibe aunque haya decoraciones encima.
    val tocarMod = if (eligiendoColorPuntual) {
            Modifier.pointerInput(marco, bmpGeometrica) {
                detectTapGestures { pos ->
                    if (marco.ancho <= 0f || marco.alto <= 0f) return@detectTapGestures
                    val px = (((pos.x - marco.x) / marco.ancho) * bmpGeometrica.width).toInt()
                    val py = (((pos.y - marco.y) / marco.alto) * bmpGeometrica.height).toInt()
                    if (px !in 0 until bmpGeometrica.width || py !in 0 until bmpGeometrica.height) return@detectTapGestures
                    val hsv = FloatArray(3)
                    android.graphics.Color.colorToHSV(bmpGeometrica.getPixel(px, py), hsv)
                    elegirColor(hsv[0])
                }
            }
        } else Modifier

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { lienzo = it }
            .clipToBounds()
            .then(tocarMod),
        contentAlignment = Alignment.Center,
    ) {
        val imagen = remember(bmpMostrado) { bmpMostrado.asImageBitmap() }
        if (modoRecorte) {
            Image(
                bitmap = imagen,
                contentDescription = "Vista previa",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (marco.x + marco.ancho / 2f - lienzo.width / 2f).roundToInt(),
                            (marco.y + marco.alto / 2f - lienzo.height / 2f).roundToInt(),
                        )
                    }
                    .requiredSize(with(densidad) { marco.ancho.toDp() }, with(densidad) { marco.alto.toDp() }),
            )
        } else Image(
            bitmap = imagen,
            contentDescription = "Vista previa",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )

        // Decoraciones sobre el área exacta de la imagen recortada. En Transformar se ve la imagen completa,
        // así que la capa ocupa el rectángulo del recorte (solo dibuja, sin gestos).
        val area = if (modoRecorte) {
            Marco(
                marco.x + t.recorte.izq * marco.ancho,
                marco.y + t.recorte.arr * marco.alto,
                t.recorte.ancho * marco.ancho,
                t.recorte.alto * marco.alto,
            )
        } else marco
        val editandoDeco = pestana == PestanaEditor.DECORACIONES
        if (area.ancho > 0f && area.alto > 0f && (editandoDeco || edicion.decoraciones.isNotEmpty())) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
                CapaDecoraciones(
                    decoraciones = edicion.decoraciones,
                    alCambiar = alCambiarDecoraciones,
                    modo = if (editandoDeco) modoDeco else null,
                    herramienta = herramientaDeco,
                    color = colorDibujo,
                    grosor = grosorDibujo,
                    fuenteMosaico = if (modoRecorte) null else bmpMostrado,
                    modifier = Modifier
                        .offset { IntOffset(area.x.roundToInt(), area.y.roundToInt()) }
                        .size(with(densidad) { area.ancho.toDp() }, with(densidad) { area.alto.toDp() })
                        .clipToBounds(),
                )
            }
        }

        if (modoRecorte) {
            val (wRot, hRot) = dimensionesRotadas(base.width, base.height, t.rotacion90)
            CapaRecorteInteractivo(
                marco = marco,
                recorte = t.recorte,
                proporcion = t.proporcion,
                vertical = t.vertical,
                ratioPantalla = ratioPantalla,
                anchoImg = wRot,
                altoImg = hRot,
                alCambiar = alCambiarRecorte,
                alSoltar = alSoltarRecorte,
                alFijarVista = { vistaCongelada = if (it) t.recorte else null },
            )
        }
    }
}

/** Tarjeta Proporción: interruptor Vertical/Horizontal y fila Original, Personalizada, Wallpaper, 1:1, 4:3, 16:9. */
@Composable
private fun TarjetaProporcion(
    proporcion: ProporcionRecorte,
    vertical: Boolean,
    alCambiarVertical: (Boolean) -> Unit,
    alElegir: (ProporcionRecorte) -> Unit,
) {
    val desplazamiento = rememberScrollState()
    TarjetaGalaxy(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                listOf(true to IconosGalaxy.Vertical, false to IconosGalaxy.Horizontal).forEach { (v, icono) ->
                    val activo = vertical == v
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (activo) Color.White else Color.Transparent)
                            .clickable { alCambiarVertical(v) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            icono,
                            if (v) "Vertical" else "Horizontal",
                            tint = if (activo) Color.Black else ColoresGalaxy.Texto.copy(alpha = 0.8f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(desplazamiento),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PROPORCIONES_GALAXY.forEach { (prop, nombre) ->
                    val activa = prop == proporcion
                    Text(
                        nombre,
                        color = if (activa) ColoresGalaxy.Texto else ColoresGalaxy.Texto.copy(alpha = 0.7f),
                        fontSize = 14.sp,
                        fontWeight = if (activa) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { alElegir(prop) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            // Dos puntos de paginación como en One UI.
            val segundaPagina = desplazamiento.maxValue > 0 && desplazamiento.value > desplazamiento.maxValue / 2
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(false, true).forEach { pagina ->
                    Box(
                        Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(if (pagina == segundaPagina) Color.White else Color.White.copy(alpha = 0.35f)),
                    )
                }
            }
        }
    }
}

/** Tarjeta Ajustar ángulo: título del modo, botones Enderezar / Perspectiva horizontal / vertical y regla. */
@Composable
private fun TarjetaAngulo(
    modo: ModoAngulo,
    transformacion: TransformacionImagen,
    alModo: (ModoAngulo) -> Unit,
    alCambiar: (Float) -> Unit,
    alSoltar: () -> Unit,
) {
    val valor = when (modo) {
        ModoAngulo.ENDEREZAR -> transformacion.enderezadoGrados
        ModoAngulo.PERSPECTIVA_H -> transformacion.perspectivaH
        ModoAngulo.PERSPECTIVA_V -> transformacion.perspectivaV
    }
    TarjetaGalaxy(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(modo.titulo, color = ColoresGalaxy.Texto, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ModoAngulo.entries.forEach { m ->
                    val v = when (m) {
                        ModoAngulo.ENDEREZAR -> transformacion.enderezadoGrados
                        ModoAngulo.PERSPECTIVA_H -> transformacion.perspectivaH
                        ModoAngulo.PERSPECTIVA_V -> transformacion.perspectivaV
                    }
                    BotonTonoGalaxy(
                        icono = m.icono,
                        descripcion = m.titulo,
                        activo = m == modo,
                        alClic = { alModo(m) },
                        valor = v.roundToInt(),
                        tamano = 48.dp,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            if (modo == ModoAngulo.ENDEREZAR) {
                ReglaGalaxy(
                    valor = valor,
                    rango = -45f..45f,
                    alCambiar = alCambiar,
                    alSoltar = alSoltar,
                    unidadesVisibles = 30f,
                    pasoMarca = 1f,
                    pasoMayor = 5f,
                    iman = 0.4f,
                )
            } else {
                ReglaGalaxy(
                    valor = valor,
                    rango = -100f..100f,
                    alCambiar = { alCambiar(it.roundToInt().toFloat()) },
                    alSoltar = alSoltar,
                    unidadesVisibles = 100f,
                    pasoMarca = 4f,
                    pasoMayor = 20f,
                )
            }
        }
    }
}

@Composable
private fun PanelFiltros(
    filtroActual: FiltroGalaxy,
    intensidad: Float,
    miniaturas: Map<FiltroGalaxy, Bitmap>,
    alElegir: (FiltroGalaxy) -> Unit,
    alCambiarIntensidad: (Float) -> Unit,
    alSoltarIntensidad: () -> Unit,
) {
    var verIntensidadSel by remember { mutableStateOf(false) }
    val verIntensidad = verIntensidadSel && filtroActual != FiltroGalaxy.ORIGINAL
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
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
            )
            Spacer(Modifier.height(8.dp))
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            itemsIndexed(FiltroGalaxy.entries) { i, f ->
                if (i == 1) PuntoSeparador()
                val seleccionado = f == filtroActual
                val thumb = miniaturas[f]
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
                            if (seleccionado && f != FiltroGalaxy.ORIGINAL) verIntensidadSel = !verIntensidad else alElegir(f)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (thumb != null) {
                        Image(
                            bitmap = remember(thumb) { thumb.asImageBitmap() },
                            contentDescription = f.etiqueta,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().padding(if (seleccionado) 3.dp else 0.dp).clip(RoundedCornerShape(9.dp)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PuntoSeparador() {
    Box(
        Modifier
            .padding(end = 8.dp)
            .size(4.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.6f)),
    )
}

/** Tono: botón Auto, fila de botones redondos con el activo centrado y regla -100..100. */
@Composable
private fun PanelTono(
    tono: TonoGalaxy,
    activo: TonoSamsung,
    autoActivo: Boolean,
    alAuto: () -> Unit,
    alElegir: (TonoSamsung) -> Unit,
    alCambiar: (Float) -> Unit,
    alSoltar: () -> Unit,
) {
    val estadoLista = rememberLazyListState(initialFirstVisibleItemIndex = activo.ordinal)
    LaunchedEffect(activo) { estadoLista.animateScrollToItem(activo.ordinal) }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            activo.etiqueta,
            color = ColoresGalaxy.Texto,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (autoActivo) Color.White else ColoresGalaxy.BotonInactivo)
                    .clickable(onClick = alAuto),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Auto",
                    color = if (autoActivo) Color.Black else ColoresGalaxy.Texto,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                val lado = 56.dp
                val margen = ((maxWidth - lado) / 2).coerceAtLeast(0.dp)
                LazyRow(
                    state = estadoLista,
                    contentPadding = PaddingValues(horizontal = margen),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(TonoSamsung.entries) { _, a ->
                        BotonTonoGalaxy(
                            icono = a.icono,
                            descripcion = a.etiqueta,
                            activo = a == activo,
                            alClic = { alElegir(a) },
                            valor = tono[a.ajuste],
                            tamano = lado,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        ReglaGalaxy(
            valor = tono[activo.ajuste].toFloat(),
            rango = -100f..100f,
            alCambiar = { alCambiar(it.roundToInt().toFloat()) },
            alSoltar = alSoltar,
            unidadesVisibles = 100f,
            pasoMarca = 4f,
            pasoMayor = 4f,
        )
    }
}

/**
 * Herramientas: tarjetas como One UI (cuatro por fila). Borrador de objetos, Ordenar y Lazo son IA y quedan fuera
 * de alcance por ahora; Color puntual ocupa su lugar con el mismo tamaño de tarjeta.
 */
@Composable
private fun PanelHerramientas(activo: Boolean, alColorPuntual: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            Modifier
                .weight(1f)
                .height(100.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(ColoresGalaxy.Tarjeta)
                .clickable(onClick = alColorPuntual)
                .padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                IconosGalaxy.ColorPuntual,
                "Color puntual",
                tint = if (activo) ColoresGalaxy.Amarillo else ColoresGalaxy.Texto,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Color puntual",
                color = ColoresGalaxy.Texto,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                softWrap = true,
            )
        }
        // Huecos de las tres herramientas de IA, para conservar el tamaño de tarjeta de One UI.
        repeat(3) { Spacer(Modifier.weight(1f)) }
    }
}

/** Tarjeta de Color puntual: tocar la imagen elige el color que se conserva; la regla ajusta el rango. */
@Composable
private fun TarjetaColorPuntual(
    colorPuntual: ColorPuntualImagen?,
    alCambiarRango: (Float) -> Unit,
    alSoltar: () -> Unit,
    alQuitar: () -> Unit,
    alListo: () -> Unit,
) {
    TarjetaGalaxy(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Quitar",
                    color = if (colorPuntual != null) ColoresGalaxy.Texto else ColoresGalaxy.TextoApagado,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = colorPuntual != null, onClick = alQuitar)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (colorPuntual != null) {
                        val muestra = android.graphics.Color.HSVToColor(floatArrayOf(colorPuntual.tono, 0.9f, 1f))
                        Box(
                            Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(Color(muestra))
                                .border(1.dp, Color.White, CircleShape),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("Color puntual", color = ColoresGalaxy.Texto, fontSize = 13.sp)
                }
                Text(
                    "Listo",
                    color = ColoresGalaxy.Amarillo,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = alListo)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            if (colorPuntual == null) {
                Text(
                    "Toca la imagen para elegir el color que quieres conservar",
                    color = ColoresGalaxy.Texto.copy(alpha = 0.75f),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = 14.dp),
                )
            } else {
                val rango = rangoDeTolerancia(colorPuntual.tolerancia)
                Text("Rango  ${rango.roundToInt()}", color = ColoresGalaxy.Texto.copy(alpha = 0.8f), fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
                ReglaGalaxy(
                    valor = rango,
                    rango = 0f..100f,
                    alCambiar = { alCambiarRango(it.roundToInt().toFloat()) },
                    alSoltar = alSoltar,
                    unidadesVisibles = 60f,
                    pasoMarca = 2f,
                    pasoMayor = 10f,
                    iman = 0f,
                )
            }
        }
    }
}

/** Hoja «Tamaño y formato»: tamaño de salida (el formato se conserva del original). */
@Composable
private fun HojaTamanoFormato(
    anchoOriginal: Int,
    altoOriginal: Int,
    mime: String,
    escala: Float,
    alElegir: (Float) -> Unit,
    alCerrar: () -> Unit,
) {
    val formato = (formatoDeReemplazo(mime) ?: formatoDeCopia(mime)).extension.uppercase()
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = alCerrar),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .padding(12.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Color(0xFF2A2A2A))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Tamaño y formato", color = ColoresGalaxy.Texto, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text("Tamaño", color = ColoresGalaxy.Amarillo, fontSize = 13.sp)
            ESCALAS_SALIDA.forEach { e ->
                val w = (anchoOriginal * e).roundToInt()
                val h = (altoOriginal * e).roundToInt()
                val nombre = if (e >= 0.999f) "Original" else "${(e * 100).roundToInt()} %"
                val dims = if (w > 0 && h > 0) " ($w × $h)" else ""
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { alElegir(e) }
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .border(2.dp, if (abs(escala - e) < 1e-3f) ColoresGalaxy.Amarillo else Color.White.copy(alpha = 0.5f), CircleShape)
                            .padding(4.dp)
                            .clip(CircleShape)
                            .background(if (abs(escala - e) < 1e-3f) ColoresGalaxy.Amarillo else Color.Transparent),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(nombre + dims, color = ColoresGalaxy.Texto, fontSize = 15.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Formato", color = ColoresGalaxy.Amarillo, fontSize = 13.sp)
            Text("$formato (igual que el original)", color = ColoresGalaxy.Texto.copy(alpha = 0.8f), fontSize = 15.sp, modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp))
        }
    }
}
