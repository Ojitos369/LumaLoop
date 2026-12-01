package com.ojitos369.lumaloop.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.ojitos369.lumaloop.editor.logica.AsideroRecorte
import com.ojitos369.lumaloop.editor.logica.Marco
import com.ojitos369.lumaloop.editor.logica.ProporcionRecorte
import com.ojitos369.lumaloop.editor.logica.RecorteNormalizado
import com.ojitos369.lumaloop.editor.logica.RectEntero
import com.ojitos369.lumaloop.editor.logica.marcoAjustado
import com.ojitos369.lumaloop.editor.logica.ratioEfectivo
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Cálculos puros del recorte espacial de video. El recorte vive normalizado (0..1) sobre el cuadro ya rotado por la
 * edición; las dimensiones en píxeles solo se resuelven al exportar. Sin Android: se prueban en la JVM.
 */
object RecorteVideo {
    /** Lado mínimo del recorte, como fracción del cuadro. */
    const val MINIMO = 0.08f

    /** Ancho y alto del cuadro tras aplicar [rotacion] (grados horarios). */
    fun tamRotado(ancho: Int, alto: Int, rotacion: Int): Pair<Int, Int> =
        if (rotacion % 180 != 0) alto to ancho else ancho to alto

    /** Rectángulo centrado más grande con [ratio] (ancho/alto en píxeles) dentro de un cuadro [ancho]x[alto]. */
    fun centrado(ratio: Float?, ancho: Int, alto: Int): RecorteNormalizado {
        if (ratio == null || !ratio.isFinite() || ratio <= 0f || ancho <= 0 || alto <= 0) return RecorteNormalizado()
        val rv = ancho.toFloat() / alto
        return if (ratio >= rv) {
            val a = rv / ratio
            RecorteNormalizado(0f, (1f - a) / 2f, 1f, (1f + a) / 2f)
        } else {
            val a = ratio / rv
            RecorteNormalizado((1f - a) / 2f, 0f, (1f + a) / 2f, 1f)
        }
    }

    /** Elige proporción y orientación y reinicia el recorte al centrado más grande sobre el cuadro rotado. */
    fun conProporcion(
        e: EdicionVideo,
        prop: ProporcionRecorte,
        vertical: Boolean,
        ratioPantalla: Float,
        ancho: Int,
        alto: Int,
    ): EdicionVideo {
        val (w, h) = tamRotado(ancho, alto, e.rotacion)
        return e.copy(proporcion = prop, vertical = vertical, recorte = centrado(ratioEfectivo(prop, vertical, ratioPantalla), w, h))
    }

    /** Orientación inicial de una proporción fija: la del cuadro ya rotado (cuadrado cuenta como vertical, como en imagen). */
    fun verticalPorDefecto(ancho: Int, alto: Int, rotacion: Int): Boolean =
        tamRotado(ancho, alto, rotacion).let { (w, h) -> h >= w }

    /** Ratio en unidades normalizadas (ancho/alto del recorte en 0..1); null si es libre. */
    fun ratioNormalizado(ratio: Float?, ancho: Int, alto: Int): Float? =
        if (ratio == null || ancho <= 0 || alto <= 0) null else ratio * alto / ancho

    /** Gira el rectángulo 90° en sentido horario junto con el cuadro: (x, y) → (1 - y, x). */
    fun rotarHorario(r: RecorteNormalizado): RecorteNormalizado =
        RecorteNormalizado(1f - r.aba, r.izq, 1f - r.arr, r.der)

    /** Desplaza sin cambiar tamaño, sin salir del cuadro. */
    fun mover(r: RecorteNormalizado, dx: Float, dy: Float): RecorteNormalizado {
        val x = (r.izq + dx).coerceIn(0f, 1f - r.ancho)
        val y = (r.arr + dy).coerceIn(0f, 1f - r.alto)
        return RecorteNormalizado(x, y, x + r.ancho, y + r.alto)
    }

    /**
     * Redimensiona desde [asidero]. Libre: esquinas y bordes independientes. Con [ratioN] (ver [ratioNormalizado]):
     * solo esquinas, la esquina opuesta queda fija y se conserva el ratio.
     */
    fun redimensionar(
        r: RecorteNormalizado,
        asidero: AsideroRecorte,
        dx: Float,
        dy: Float,
        ratioN: Float?,
        lim: RecorteNormalizado = RecorteNormalizado(),
    ): RecorteNormalizado {
        if (asidero == AsideroRecorte.CENTRO) return mover(r, dx, dy)
        val derecha = asidero == AsideroRecorte.SUP_DER || asidero == AsideroRecorte.INF_DER || asidero == AsideroRecorte.DERECHA
        val izquierda = asidero == AsideroRecorte.SUP_IZQ || asidero == AsideroRecorte.INF_IZQ || asidero == AsideroRecorte.IZQUIERDA
        val abajo = asidero == AsideroRecorte.INF_IZQ || asidero == AsideroRecorte.INF_DER || asidero == AsideroRecorte.ABAJO
        val arriba = asidero == AsideroRecorte.SUP_IZQ || asidero == AsideroRecorte.SUP_DER || asidero == AsideroRecorte.ARRIBA
        if (ratioN == null || !ratioN.isFinite() || ratioN <= 0f) {
            var izq = r.izq; var der = r.der; var arr = r.arr; var aba = r.aba
            if (izquierda) izq = (izq + dx).coerceIn(lim.izq, der - MINIMO)
            if (derecha) der = (der + dx).coerceIn(izq + MINIMO, lim.der)
            if (arriba) arr = (arr + dy).coerceIn(lim.arr, aba - MINIMO)
            if (abajo) aba = (aba + dy).coerceIn(arr + MINIMO, lim.aba)
            return RecorteNormalizado(izq, arr, der, aba)
        }
        if (!(derecha || izquierda) || !(arriba || abajo)) return r // bordes: no aplican con ratio fijo
        val ax = if (derecha) r.izq else r.der
        val ay = if (abajo) r.arr else r.aba
        val porX = r.ancho + (if (derecha) dx else -dx)
        val porY = (r.alto + (if (abajo) dy else -dy)) * ratioN
        val maxW = min(if (derecha) lim.der - ax else ax - lim.izq, (if (abajo) lim.aba - ay else ay - lim.arr) * ratioN)
        val minW = min(max(MINIMO, MINIMO * ratioN), maxW)
        val w = ((porX + porY) / 2f).coerceIn(minW, maxW)
        val h = w / ratioN
        val izq = if (derecha) ax else ax - w
        val arr = if (abajo) ay else ay - h
        return RecorteNormalizado(izq, arr, izq + w, arr + h)
    }


    // ---- Marco fijo y centrado: lo que se mueve es el video ----

    /**
     * Dónde se dibuja el cuadro rotado completo (rectángulo de pantalla, puede salirse del lienzo) para que la zona
     * [r] llene el marco centrado: la mayor caja con la proporción de [r] (en píxeles de [ancho]×[alto]) que cabe.
     */
    fun marcoVista(lienzoW: Float, lienzoH: Float, r: RecorteNormalizado, ancho: Int, alto: Int): Marco {
        if (ancho <= 0 || alto <= 0 || lienzoW <= 0f || lienzoH <= 0f || r.ancho <= 0f || r.alto <= 0f) return Marco(0f, 0f, 0f, 0f)
        val caja = marcoAjustado(lienzoW, lienzoH, (r.ancho * ancho * 1000f).roundToInt().coerceAtLeast(1), (r.alto * alto * 1000f).roundToInt().coerceAtLeast(1))
        val w = caja.ancho / r.ancho
        val h = caja.alto / r.alto
        return Marco(caja.x - r.izq * w, caja.y - r.arr * h, w, h)
    }

    /** Zona del cuadro (0..1) que cae dentro del lienzo dado el [vista]: tope para los asideros. */
    fun visible(vista: Marco, lienzoW: Float, lienzoH: Float): RecorteNormalizado {
        if (vista.ancho <= 0f || vista.alto <= 0f) return RecorteNormalizado()
        val izq = (-vista.x / vista.ancho).coerceIn(0f, 1f)
        val arr = (-vista.y / vista.alto).coerceIn(0f, 1f)
        val der = ((lienzoW - vista.x) / vista.ancho).coerceIn(izq, 1f)
        val aba = ((lienzoH - vista.y) / vista.alto).coerceIn(arr, 1f)
        return RecorteNormalizado(izq, arr, der, aba)
    }

    /** Arrastrar el video [dx],[dy] (fracción del cuadro, hacia donde va el dedo): el recorte va al revés y nunca sale del cuadro. */
    fun moverConVideo(r: RecorteNormalizado, dx: Float, dy: Float): RecorteNormalizado {
        val izq = (r.izq - dx).coerceIn(0f, (1f - r.ancho).coerceAtLeast(0f))
        val arr = (r.arr - dy).coerceIn(0f, (1f - r.alto).coerceAtLeast(0f))
        return RecorteNormalizado(izq, arr, izq + r.ancho, arr + r.alto)
    }

    /** Pinch: [zoom] > 1 acerca el video (recorte menor), < 1 lo aleja hasta cubrir el cuadro. Conserva proporción y centro. */
    fun escalarConVideo(r: RecorteNormalizado, zoom: Float): RecorteNormalizado {
        if (zoom <= 0f || !zoom.isFinite() || r.ancho <= 0f || r.alto <= 0f) return r
        val f = (1f / zoom).coerceAtMost(1f / max(r.ancho, r.alto)).coerceAtLeast(MINIMO / min(r.ancho, r.alto))
        val w = r.ancho * f
        val h = r.alto * f
        val izq = ((r.izq + r.der) / 2f - w / 2f).coerceIn(0f, (1f - w).coerceAtLeast(0f))
        val arr = ((r.arr + r.aba) / 2f - h / 2f).coerceIn(0f, (1f - h).coerceAtLeast(0f))
        return RecorteNormalizado(izq, arr, izq + w, arr + h)
    }

    /** Par más cercano (607.5 → 608), al menos 2. */
    private fun par(v: Float): Int = max(2, (v / 2f).roundToInt() * 2)

    /** Rectángulo en píxeles con lados pares (los codificadores los exigen) dentro de [ancho]x[alto]. */
    fun pixeles(r: RecorteNormalizado, ancho: Int, alto: Int): RectEntero {
        val w = min(par(r.ancho * ancho), max(2, ancho / 2 * 2))
        val h = min(par(r.alto * alto), max(2, alto / 2 * 2))
        val x = (r.izq * ancho).roundToInt().coerceIn(0, max(0, ancho - w))
        val y = (r.arr * alto).roundToInt().coerceIn(0, max(0, alto - h))
        return RectEntero(x, y, x + w, y + h)
    }

    /** Dimensiones del MP4 de salida para un video de [ancho]x[alto] (sin rotar) con la edición [e]. */
    fun dimensionesSalida(e: EdicionVideo, ancho: Int, alto: Int): Pair<Int, Int> {
        val (w, h) = tamRotado(ancho, alto, e.rotacion)
        if (e.recorte.esCompleto) return w to h
        val p = pixeles(e.recorte, w, h)
        return p.ancho to p.alto
    }

    /**
     * Parámetros de `androidx.media3.effect.Crop` (izq, der, abajo, arriba) en NDC (-1..1, arriba = 1) para el
     * rectángulo en píxeles [p] sobre un cuadro [ancho]x[alto].
     */
    fun ndc(p: RectEntero, ancho: Int, alto: Int): FloatArray = floatArrayOf(
        -1f + 2f * p.izq / ancho,
        -1f + 2f * p.der / ancho,
        1f - 2f * p.aba / alto,
        1f - 2f * p.arr / alto,
    )

    /** NDC directo del recorte normalizado (cuando no se conocen las dimensiones en píxeles). */
    fun ndc(r: RecorteNormalizado): FloatArray =
        floatArrayOf(-1f + 2f * r.izq, -1f + 2f * r.der, 1f - 2f * r.aba, 1f - 2f * r.arr)
}

/** Lado mayor / lado menor de la pantalla física completa (incluye barras del sistema): base de Wallpaper. */
internal fun ratioPantallaCompleta(c: android.content.Context): Float {
    val wm = c.getSystemService(android.view.WindowManager::class.java)
    val b = if (android.os.Build.VERSION.SDK_INT >= 30 && wm != null) wm.maximumWindowMetrics.bounds.let { it.width() to it.height() }
    else c.resources.displayMetrics.let { it.widthPixels to it.heightPixels }
    val mayor = max(b.first, b.second).toFloat()
    val menor = min(b.first, b.second).toFloat()
    return if (menor > 0f) mayor / menor else 16f / 9f
}

/**
 * Marco de recorte sobre el video. [marco] es donde se dibuja el cuadro rotado completo (ver [RecorteVideo.marcoVista]):
 * el recorte queda siempre en el centro. Con [activo]: arrastrar o pellizcar mueve/escala el VIDEO ([alCambiar] recibe
 * el recorte ya ajustado); esquinas (y bordes en libre) redimensionan el marco y [alSoltar] llega al terminar, cuando
 * el marco se recentra. Sin [activo] solo vela lo que queda fuera.
 */
@Composable
internal fun MarcoRecorteVideo(
    recorte: RecorteNormalizado,
    marco: Marco,
    lienzoAncho: Float,
    lienzoAlto: Float,
    ratioN: Float?,
    activo: Boolean,
    alCambiar: (RecorteNormalizado) -> Unit,
    modifier: Modifier = Modifier,
    alSoltar: () -> Unit = {},
) {
    val soltar by rememberUpdatedState(alSoltar)
    val actual by rememberUpdatedState(recorte)
    val vista by rememberUpdatedState(marco)
    val ratio by rememberUpdatedState(ratioN)
    val cambiar by rememberUpdatedState(alCambiar)
    // Marco en edición por asidero: no toca el recorte hasta soltar (el marco no se mueve mientras se estira).
    var borrador by remember { mutableStateOf<RecorteNormalizado?>(null) }
    val gestos = if (!activo) Modifier else Modifier.pointerInput(Unit) {
        val radio = 28.dp.toPx()
        awaitEachGesture {
            val abajoInicial = awaitFirstDown(requireUnconsumed = false)
            val m = vista
            if (m.ancho <= 0f) return@awaitEachGesture
            val r = actual
            val p = abajoInicial.position
            val l = m.x + r.izq * m.ancho; val d = m.x + r.der * m.ancho
            val t = m.y + r.arr * m.alto; val b = m.y + r.aba * m.alto
            val esquinas = listOf(
                AsideroRecorte.SUP_IZQ to Offset(l, t), AsideroRecorte.SUP_DER to Offset(d, t),
                AsideroRecorte.INF_IZQ to Offset(l, b), AsideroRecorte.INF_DER to Offset(d, b),
            )
            val cerca = esquinas.minByOrNull { hypot(it.second.x - p.x, it.second.y - p.y) }
                ?.takeIf { hypot(it.second.x - p.x, it.second.y - p.y) <= radio }?.first
            val dentroY = p.y in (t - radio)..(b + radio); val dentroX = p.x in (l - radio)..(d + radio)
            val asidero = cerca ?: when {
                ratio == null && dentroY && abs(p.x - l) <= radio -> AsideroRecorte.IZQUIERDA
                ratio == null && dentroY && abs(p.x - d) <= radio -> AsideroRecorte.DERECHA
                ratio == null && dentroX && abs(p.y - t) <= radio -> AsideroRecorte.ARRIBA
                ratio == null && dentroX && abs(p.y - b) <= radio -> AsideroRecorte.ABAJO
                else -> null
            }
            val limite = RecorteVideo.visible(m, lienzoAncho, lienzoAlto)
            do {
                val ev = awaitPointerEvent()
                val pan = ev.calculatePan()
                if (asidero != null) {
                    if (pan != Offset.Zero) {
                        borrador = RecorteVideo.redimensionar(borrador ?: r, asidero, pan.x / m.ancho, pan.y / m.alto, ratio, limite)
                        ev.changes.forEach { it.consume() }
                    }
                } else {
                    val zoom = ev.calculateZoom()
                    if (zoom != 1f || pan != Offset.Zero) {
                        var n = actual
                        if (zoom != 1f) { n = RecorteVideo.escalarConVideo(n, zoom) }
                        val mv = vista // tras escalar el marco cambia en el siguiente cuadro; el pan usa el último conocido
                        if (pan != Offset.Zero && mv.ancho > 0f) n = RecorteVideo.moverConVideo(n, pan.x / mv.ancho, pan.y / mv.alto)
                        cambiar(n)
                        ev.changes.forEach { it.consume() }
                    }
                }
            } while (ev.changes.any { it.pressed })
            if (asidero != null) {
                borrador?.let { cambiar(it) }
                borrador = null
            }
            soltar()
        }
    }
    Canvas(modifier.fillMaxSize().then(gestos)) {
        if (marco.ancho <= 0f || recorte.esCompleto && !activo) return@Canvas
        val rr = borrador ?: recorte
        val l = marco.x + rr.izq * marco.ancho; val d = marco.x + rr.der * marco.ancho
        val t = marco.y + rr.arr * marco.alto; val b = marco.y + rr.aba * marco.alto
        val velo = Color.Black.copy(alpha = if (activo) 0.55f else 1f)
        drawRect(velo, Offset(marco.x, marco.y), Size(marco.ancho, t - marco.y))
        drawRect(velo, Offset(marco.x, b), Size(marco.ancho, marco.y + marco.alto - b))
        drawRect(velo, Offset(marco.x, t), Size(l - marco.x, b - t))
        drawRect(velo, Offset(d, t), Size(marco.x + marco.ancho - d, b - t))
        if (!activo) return@Canvas
        val fino = 1.dp.toPx()
        drawRect(Color.White, Offset(l, t), Size(d - l, b - t), style = Stroke(fino * 1.5f))
        for (i in 1..2) {
            val x = l + (d - l) * i / 3f; val y = t + (b - t) * i / 3f
            drawLine(Color.White.copy(alpha = 0.5f), Offset(x, t), Offset(x, b), fino)
            drawLine(Color.White.copy(alpha = 0.5f), Offset(l, y), Offset(d, y), fino)
        }
        val largo = min(18.dp.toPx(), min(d - l, b - t) / 2f)
        val grosor = 3.dp.toPx()
        listOf(Offset(l, t) to Offset(1f, 1f), Offset(d, t) to Offset(-1f, 1f), Offset(l, b) to Offset(1f, -1f), Offset(d, b) to Offset(-1f, -1f))
            .forEach { (c, s) ->
                // Esquinas blancas gruesas como la galería.
                drawLine(Color.White, c, Offset(c.x + s.x * largo, c.y), grosor)
                drawLine(Color.White, c, Offset(c.x, c.y + s.y * largo), grosor)
            }
    }
}

/** Coloca el contenido en (x, y) con tamaño fijo w×h en píxeles aunque exceda al padre (el padre recorta). */
internal fun Modifier.colocarFijo(x: Int, y: Int, w: Int, h: Int): Modifier = layout { m, _ ->
    val p = m.measure(Constraints.fixed(w.coerceAtLeast(1), h.coerceAtLeast(1)))
    layout(0, 0) { p.place(x, y) }
}
