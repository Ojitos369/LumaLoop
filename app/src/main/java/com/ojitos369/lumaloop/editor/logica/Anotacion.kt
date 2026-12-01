package com.ojitos369.lumaloop.editor.logica

import kotlin.math.min
import kotlin.math.roundToInt

/** Punto en coordenadas normalizadas de la imagen (0..1 en cada eje). */
data class Punto(val x: Float, val y: Float)

/** Trazo a mano alzada: [grosor] es fracción del lado menor de la imagen; [color] en ARGB. */
data class Trazo(val puntos: List<Punto>, val color: Int, val grosor: Float)

/** Rectángulo donde queda la imagen dentro de un lienzo. */
data class Marco(val x: Float, val y: Float, val ancho: Float, val alto: Float)

/** Tamaño acotado a [lado] en el lado mayor, conservando proporción y sin agrandar. */
fun tamanoAcotado(ancho: Int, alto: Int, lado: Int = 2048): Pair<Int, Int> {
    if (ancho <= 0 || alto <= 0) return 0 to 0
    val mayor = maxOf(ancho, alto)
    if (mayor <= lado) return ancho to alto
    val f = lado.toFloat() / mayor
    return (ancho * f).roundToInt().coerceAtLeast(1) to (alto * f).roundToInt().coerceAtLeast(1)
}

/** Dónde queda una imagen `imgW × imgH` dentro de un lienzo con ajuste «Fit» (centrada, con franjas). */
fun marcoAjustado(lienzoW: Float, lienzoH: Float, imgW: Int, imgH: Int): Marco {
    if (imgW <= 0 || imgH <= 0 || lienzoW <= 0f || lienzoH <= 0f) return Marco(0f, 0f, 0f, 0f)
    val f = min(lienzoW / imgW, lienzoH / imgH)
    val w = imgW * f
    val h = imgH * f
    return Marco((lienzoW - w) / 2f, (lienzoH - h) / 2f, w, h)
}
