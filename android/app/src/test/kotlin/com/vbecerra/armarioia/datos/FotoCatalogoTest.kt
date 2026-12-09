package com.vbecerra.armarioia.datos

import com.vbecerra.armarioia.ui.armario.EstadoPrenda
import com.vbecerra.armarioia.ui.armario.FotoNueva
import com.vbecerra.armarioia.ui.armario.ReglasIA
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FotoCatalogoTest {

    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    @Test
    fun `la mascara cambia solo el alfa y conserva los canales rgb`() {
        val px = intArrayOf(argb(180, 25, 210), argb(14, 220, 91))
        val rgbOriginal = px.map { it and 0x00FFFFFF }.toIntArray()
        FotoCatalogo.aplicarMascara(px, intArrayOf(128, 0))
        assertArrayEquals(rgbOriginal, px.map { it and 0x00FFFFFF }.toIntArray())
        assertEquals(128, px[0] ushr 24)
        assertEquals(0, px[1] ushr 24)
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
    fun `la sugerencia no reemplaza la categoria que la persona eligio`() {
        val estado = EstadoPrenda(
            categorias = listOf(Categoria(2, "cárdigan", "abrigo")),
            categoriaId = 2,
        )
        assertEquals(2, ReglasIA.aplicar(estado, sugerencia).categoriaId)
    }

    @Test
    fun `texto de la ia avisa si no esta muy segura`() {
        assertEquals(
            "Datos sugeridos con baja confianza: jean · Azul, azul, negro · rayas. Revísalos abajo antes de guardar.",
            ReglasIA.textoListo(sugerencia),
        )
        assertFalse(ReglasIA.textoListo(sugerencia.copy(confianza = 0.9)).contains("baja confianza"))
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
