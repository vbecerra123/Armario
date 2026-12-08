package com.vbecerra.armarioia.datos

import com.vbecerra.armarioia.ui.armario.EstadoPrenda
import com.vbecerra.armarioia.ui.armario.FotoNueva
import com.vbecerra.armarioia.ui.armario.ReglasIA
import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FotoCatalogoTest {

    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun rojo(p: Int) = (p shr 16) and 0xFF
    private fun verde(p: Int) = (p shr 8) and 0xFF
    private fun azul(p: Int) = p and 0xFF

    /**
     * Paridad con la web: valores calculados con calcularMatriz() de Armario/docs/lib/ajuste-foto.js en Node
     * (2026-12-08) para las mismas entradas. Si la web cambia sus números, esta prueba avisa.
     */
    @Test
    fun `la matriz de color es la misma que calcula la web`() {
        val azulado = FotoCatalogo.calcularMatriz(IntArray(1000) { argb(180, 195, 215) })
        val webAzulado = floatArrayOf(
            1.413779f, -0.054098f, -0.004982f, 0f, -0.122549f, -0.017221f, 1.282226f, -0.004982f, 0f, -0.122549f,
            -0.017221f, -0.054098f, 1.214018f, 0f, -0.122549f, 0f, 0f, 0f, 1f, 0f,
        )
        assertArrayEquals(webAzulado, azulado, 1e-3f)

        val mezcla = FotoCatalogo.calcularMatriz(IntArray(3000) { argb((it * 37) % 256, (it * 91) % 256, (it * 53) % 256) })
        val webMezcla = floatArrayOf(
            1.051367f, -0.043081f, -0.004349f, 0f, -0.003937f, -0.012806f, 1.021092f, -0.004349f, 0f, -0.003937f,
            -0.012806f, -0.043081f, 1.059824f, 0f, -0.003937f, 0f, 0f, 0f, 1f, 0f,
        )
        assertArrayEquals(webMezcla, mezcla, 1e-3f)
    }

    @Test
    fun `una foto bien expuesta y gris casi no cambia`() {
        // Degradado de grises de 0 a 255: niveles completos, sin dominante de color
        val px = IntArray(256 * 8) { argb(it % 256, it % 256, it % 256) }
        val m = FotoCatalogo.calcularMatriz(px)
        val esperado = floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
        for (i in m.indices) assertTrue("m[$i]=${m[i]}", abs(m[i] - esperado[i]) < 0.1f)
    }

    @Test
    fun `corregir color conserva el alfa y mide solo sobre la prenda`() {
        val px = IntArray(400) { if (it < 200) argb(200, 200, 200) else 0x00336699 }
        val mascara = IntArray(400) { if (it < 200) 255 else 0 }
        FotoCatalogo.corregirColor(px, mascara)
        assertEquals(0x00, px[300] ushr 24) // el alfa de fuera no cambia
        assertEquals(0xFF, px[0] ushr 24)
        val g = px[0]
        assertTrue(abs(rojo(g) - verde(g)) <= 2 && abs(verde(g) - azul(g)) <= 2) // un gris sigue gris
    }

    @Test
    fun `con muy pocos pixeles de prenda no se toca el color`() {
        val px = IntArray(1000) { argb(10, 20, 30) }
        val copia = px.copyOf()
        FotoCatalogo.corregirColor(px, IntArray(1000) { if (it < 50) 255 else 0 })
        assertArrayEquals(copia, px)
    }

    @Test
    fun `cobertura y mascara util entre 5 y 95 por ciento`() {
        assertEquals(0.5f, FotoCatalogo.cobertura(IntArray(100) { if (it < 50) 255 else 0 }), 0.001f)
        assertTrue(FotoCatalogo.mascaraUtil(IntArray(100) { if (it < 50) 255 else 0 }))
        assertFalse(FotoCatalogo.mascaraUtil(IntArray(100) { if (it < 3) 255 else 0 }))  // casi vacía
        assertFalse(FotoCatalogo.mascaraUtil(IntArray(100) { if (it < 97) 255 else 0 })) // casi toda la imagen
    }

    @Test
    fun `caja con margen de 8 por ciento y sin salirse de la imagen`() {
        val w = 100; val h = 100
        val m = IntArray(w * h)
        for (y in 20 until 70) for (x in 30 until 80) m[y * w + x] = 255
        assertEquals(FotoCatalogo.Caja(26, 16, 58, 58), FotoCatalogo.caja(m, w, h))
        val borde = IntArray(w * h); for (y in 0 until 50) for (x in 0 until 50) borde[y * w + x] = 255
        assertEquals(FotoCatalogo.Caja(0, 0, 54, 54), FotoCatalogo.caja(borde, w, h))
        assertNull(FotoCatalogo.caja(IntArray(w * h), w, h))
    }

    @Test
    fun `la prenda queda centrada ocupando maximo el 84 por ciento`() {
        val alta = FotoCatalogo.ubicar(500, 1000) // limita el alto
        assertEquals(1440 * 0.84f, alta.alto, 0.5f)
        assertEquals((1080 - alta.ancho) / 2, alta.x, 0.5f)
        val ancha = FotoCatalogo.ubicar(1000, 500) // limita el ancho
        assertEquals(1080 * 0.84f, ancha.ancho, 0.5f)
        assertEquals((1440 - ancha.alto) / 2, ancha.y, 0.5f)
    }

    // ------------------------------------------------------------------ IA
    private val sugerencia = SugerenciaIA(
        categoriaId = 9, categoria = "jean", colores = listOf("Azul", "azul", "negro"), estampado = "rayas",
        formalidad = 7, calidez = 0, aptaLluvia = true, ocasiones = listOf(Ocasion(1, "diario"), Ocasion(3, "universidad")),
        nombreSugerido = "jean azul clásico", confianza = 0.5,
    )

    @Test
    fun `la sugerencia llena el formulario sin pisar el nombre escrito`() {
        val vacio = ReglasIA.aplicar(EstadoPrenda(), sugerencia)
        assertEquals("jean azul clásico", vacio.nombre)
        assertEquals(9, vacio.categoriaId)
        assertEquals(listOf("azul", "negro"), vacio.colores)
        assertEquals("rayas", vacio.estampado)
        assertEquals(5, vacio.formalidad) // se acota a 1-5
        assertEquals(1, vacio.calidez)
        assertTrue(vacio.aptaLluvia)
        assertEquals(setOf(1, 3), vacio.ocasionIds)

        val conNombre = ReglasIA.aplicar(EstadoPrenda(nombre = "Mi jean"), sugerencia.copy(estampado = "rarísimo"))
        assertEquals("Mi jean", conNombre.nombre)
        assertEquals("liso", conNombre.estampado) // estampado desconocido: se deja el que había
    }

    @Test
    fun `texto de la ia avisa si no esta muy segura`() {
        assertEquals(
            "✨ La IA llenó los datos (no está muy segura): jean · Azul, azul, negro · rayas. Revísalos abajo antes de guardar.",
            ReglasIA.textoListo(sugerencia),
        )
        assertFalse(ReglasIA.textoListo(sugerencia.copy(confianza = 0.9)).contains("no está muy segura"))
    }

    @Test
    fun `que foto se guarda segun antes y despues`() {
        val original = FotoNueva(byteArrayOf(1)); val mejorada = FotoNueva(byteArrayOf(2))
        assertArrayEquals(byteArrayOf(2), EstadoPrenda(fotoOriginal = original, fotoMejorada = mejorada, usarMejorada = true).fotoParaGuardar)
        assertArrayEquals(byteArrayOf(1), EstadoPrenda(fotoOriginal = original, fotoMejorada = mejorada, usarMejorada = false).fotoParaGuardar)
        // si "original" es la foto que ya estaba guardada, no se sube nada
        assertNull(EstadoPrenda(fotoOriginal = original, fotoMejorada = mejorada, usarMejorada = false, origenGuardado = true).fotoParaGuardar)
        assertNull(EstadoPrenda().fotoParaGuardar)
    }
}
