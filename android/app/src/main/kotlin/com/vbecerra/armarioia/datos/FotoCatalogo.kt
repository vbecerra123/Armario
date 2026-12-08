package com.vbecerra.armarioia.datos

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Cálculos de la "foto de catálogo", sin Android (se prueban en JVM).
 * Copia fiel de Armario/docs/lib/ajuste-foto.js (calcularMatriz), mejorar-foto.js (corregirColor, lienzo final)
 * y mascara.js (cobertura, caja). Si la web cambia sus números, cámbialos aquí.
 * Los píxeles van como Int ARGB (lo que da Bitmap.getPixels); la máscara, como valores 0-255 por píxel.
 */
object FotoCatalogo {
    // mejorar-foto.js
    const val ANCHO_FINAL = 1080
    const val ALTO_FINAL = 1440
    const val COLOR_FONDO = 0xFFF4F1EC.toInt()
    const val OCUPA = 0.84f
    const val CONTRASTE = 1.05f
    const val COBERTURA_MIN = 0.05f
    const val COBERTURA_MAX = 0.95f
    // mascara.js
    const val MARGEN_CAJA = 0.08f
    // ajuste-foto.js
    private const val LR = 0.2126f
    private const val LG = 0.7152f
    private const val LB = 0.0722f
    private const val SATURACION = 1.06f

    private fun limitar(v: Float, minimo: Float, maximo: Float) = min(maximo, max(minimo, v))
    private fun rojo(p: Int) = (p shr 16) and 0xFF
    private fun verde(p: Int) = (p shr 8) and 0xFF
    private fun azul(p: Int) = p and 0xFF

    /**
     * Matriz de color 4×5 (por filas; la última columna va de 0 a 1), igual que calcularMatriz() de la web:
     * balance de blancos con zonas claras casi grises (±8 %), niveles (percentiles 0,5 % / 99,5 %),
     * brillo si quedó oscura (máx. +8 %) y saturación 1,06.
     */
    fun calcularMatriz(px: IntArray): FloatArray {
        val total = px.size
        var sr = 0.0; var sg = 0.0; var sb = 0.0; var n = 0
        for (p in px) {
            val r = rojo(p); val g = verde(p); val b = azul(p)
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            if (mx > 150 && mx - mn < 40) { sr += r; sg += g; sb += b; n++ }
        }
        var gr = 1f; var gg = 1f; var gb = 1f
        if (n > total * 0.03) {
            val media = (sr + sg + sb) / (3 * n)
            gr = limitar((media / (sr / n)).toFloat(), 0.92f, 1.08f)
            gg = limitar((media / (sg / n)).toFloat(), 0.92f, 1.08f)
            gb = limitar((media / (sb / n)).toFloat(), 0.92f, 1.08f)
        }

        val hist = IntArray(256); val histMax = IntArray(256); val histMin = IntArray(256)
        fun idx(v: Float) = limitar(v.roundToInt().toFloat(), 0f, 255f).toInt()
        for (p in px) {
            val r = rojo(p) * gr; val g = verde(p) * gg; val b = azul(p) * gb
            hist[idx(LR * r + LG * g + LB * b)]++
            histMax[idx(max(r, max(g, b)))]++
            histMin[idx(min(r, min(g, b)))]++
        }
        fun percentil(p: Double, h: IntArray = hist): Int {
            var acumulado = 0
            for (v in 0..255) { acumulado += h[v]; if (acumulado >= total * p) return v }
            return 255
        }
        val bajo = min(percentil(0.005, histMin), 25)
        val alto = max(percentil(0.995), 200)
        val k = min(255f / max(alto - bajo, 1), 1.25f)

        var suma = 0.0
        for (v in 0..255) suma += hist[v] * limitar((v - bajo) * k, 0f, 255f)
        val promedio = suma / total
        val brillo = if (promedio < 115) limitar((115 / max(promedio, 1.0)).toFloat(), 1f, 1.08f) else 1f
        val a = min(k * brillo, 255f / max(percentil(0.995, histMax) - bajo, 1))

        val s = SATURACION
        val sat = arrayOf(
            floatArrayOf((1 - s) * LR + s, (1 - s) * LG, (1 - s) * LB),
            floatArrayOf((1 - s) * LR, (1 - s) * LG + s, (1 - s) * LB),
            floatArrayOf((1 - s) * LR, (1 - s) * LG, (1 - s) * LB + s),
        )
        val ganancia = floatArrayOf(a * gr, a * gg, a * gb)
        val desplazamiento = (-bajo * a) / 255f
        val m = FloatArray(20)
        for (f in 0 until 3) {
            m[f * 5] = sat[f][0] * ganancia[0]
            m[f * 5 + 1] = sat[f][1] * ganancia[1]
            m[f * 5 + 2] = sat[f][2] * ganancia[2]
            m[f * 5 + 3] = 0f
            m[f * 5 + 4] = desplazamiento
        }
        m[18] = 1f
        return m
    }

    /**
     * corregirColor() de mejorar-foto.js: mide solo sobre la prenda (máscara ≥ 200) con una muestra de ~60.000 píxeles,
     * aplica la matriz y un contraste suave (1,05). Modifica [px] (conserva el alfa).
     */
    fun corregirColor(px: IntArray, mascara: IntArray?) {
        val paso = max(1, px.size / 60000)
        val muestra = ArrayList<Int>(px.size / paso + 1)
        var i = 0
        while (i < px.size) {
            if (mascara == null || mascara[i] >= 200) muestra.add(px[i])
            i += paso
        }
        if (muestra.size < 100) return // la web pide 400 valores RGBA = 100 píxeles
        val m = calcularMatriz(muestra.toIntArray())
        val o0 = m[4] * 255; val o1 = m[9] * 255; val o2 = m[14] * 255
        val k = CONTRASTE; val b = 128 * (1 - CONTRASTE)
        fun canal(v: Float) = limitar(v * k + b, 0f, 255f).roundToInt()
        for (j in px.indices) {
            val p = px[j]
            val r = rojo(p); val g = verde(p); val bl = azul(p)
            val nr = canal(m[0] * r + m[1] * g + m[2] * bl + o0)
            val ng = canal(m[5] * r + m[6] * g + m[7] * bl + o1)
            val nb = canal(m[10] * r + m[11] * g + m[12] * bl + o2)
            px[j] = (p and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
        }
    }

    /** Fracción de la imagen que es prenda (máscara ≥ 128). */
    fun cobertura(mascara: IntArray): Float = if (mascara.isEmpty()) 0f else mascara.count { it >= 128 }.toFloat() / mascara.size

    /** ¿La máscara sirve? Si está vacía o es casi toda la imagen, solo se corrige el color (como la web). */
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
