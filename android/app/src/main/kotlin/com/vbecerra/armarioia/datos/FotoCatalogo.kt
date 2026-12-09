package com.vbecerra.armarioia.datos

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Cálculos de la "foto de catálogo", sin Android (se prueban en JVM).
 * Comparte la geometría con mejorar-foto.js y mascara.js. Los RGB de la prenda no se corrigen.
 * Los píxeles van como Int ARGB (lo que da Bitmap.getPixels); la máscara, como valores 0-255 por píxel.
 */
object FotoCatalogo {
    const val ANCHO_FINAL = 1080
    const val ALTO_FINAL = 1440
    const val COLOR_FONDO = 0xFFF4F1EC.toInt()
    const val OCUPA = 0.84f
    const val COBERTURA_MIN = 0.05f
    const val COBERTURA_MAX = 0.95f
    // mascara.js
    const val MARGEN_CAJA = 0.08f

    /** Aplica la máscara de recorte solo al alfa; los canales RGB de la prenda quedan intactos. */
    fun aplicarMascara(px: IntArray, mascara: IntArray) {
        for (i in px.indices) px[i] = (px[i] and 0x00FFFFFF) or (mascara[i] shl 24)
    }

    /** Fracción de la imagen que es prenda (máscara ≥ 128). */
    fun cobertura(mascara: IntArray): Float = if (mascara.isEmpty()) 0f else mascara.count { it >= 128 }.toFloat() / mascara.size

    /** ¿La máscara sirve? Si está vacía o es casi toda la imagen, se conserva la foto sin recortarla. */
    fun mascaraUtil(mascara: IntArray): Boolean = cobertura(mascara) in COBERTURA_MIN..COBERTURA_MAX

    data class Caja(val x: Int, val y: Int, val ancho: Int, val alto: Int)

    /** Rectángulo de la prenda (≥ 128) con un margen del 8 %. null si no hay prenda. */
    fun caja(mascara: IntArray, w: Int, h: Int, margen: Float = MARGEN_CAJA): Caja? {
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) {
            if (mascara[y * w + x] < 128) continue
            if (x < x0) x0 = x; if (x > x1) x1 = x
            if (y < y0) y0 = y; if (y > y1) y1 = y
        }
        if (x1 < 0) return null
        val mx = ((x1 - x0 + 1) * margen).roundToInt(); val my = ((y1 - y0 + 1) * margen).roundToInt()
        x0 = max(0, x0 - mx); y0 = max(0, y0 - my)
        x1 = min(w - 1, x1 + mx); y1 = min(h - 1, y1 + my)
        return Caja(x0, y0, x1 - x0 + 1, y1 - y0 + 1)
    }

    /** Dónde va la prenda en el lienzo de 1080×1440: centrada y ocupando como máximo el 84 %. */
    data class Ubicacion(val x: Float, val y: Float, val ancho: Float, val alto: Float)

    fun ubicar(anchoPrenda: Int, altoPrenda: Int): Ubicacion {
        val escala = min(ANCHO_FINAL * OCUPA / anchoPrenda, ALTO_FINAL * OCUPA / altoPrenda)
        val dw = anchoPrenda * escala; val dh = altoPrenda * escala
        return Ubicacion((ANCHO_FINAL - dw) / 2, (ALTO_FINAL - dh) / 2, dw, dh)
    }
}
