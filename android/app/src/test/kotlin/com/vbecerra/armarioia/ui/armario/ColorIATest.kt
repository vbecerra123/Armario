package com.vbecerra.armarioia.ui.armario

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "¿De qué color es?": textos y aviso de color para personas con daltonismo. */
class ColorIATest {

    @Test
    fun textoColoresJuntaConY() {
        assertEquals("", ReglasIA.textoColores(emptyList()))
        assertEquals("verde oliva", ReglasIA.textoColores(listOf("verde oliva")))
        assertEquals("verde oliva y café", ReglasIA.textoColores(listOf("verde oliva", "café")))
        assertEquals("negro, gris y blanco", ReglasIA.textoColores(listOf("negro", "gris", "blanco")))
    }

    @Test
    fun normalizarQuitaVaciosYRepetidos() {
        assertEquals(listOf("verde", "café"), ReglasIA.normalizarColores(listOf(" Verde", "café", "VERDE", "")))
    }

    @Test
    fun sinAvisoSiCoincideONoHayQueComparar() {
        assertNull(ReglasIA.avisoColor(emptyList(), listOf("café")))
        assertNull(ReglasIA.avisoColor(listOf("café"), emptyList()))
        assertNull(ReglasIA.avisoColor(listOf("Café", "negro"), listOf("negro", "café")))
    }

    @Test
    fun avisaSiElPrincipalNoEsLoQueVeLaIA() {
        val aviso = ReglasIA.avisoColor(listOf("verde", "negro"), listOf("café", "beige"))
        assertTrue(aviso!!.contains("Marcaste verde"))
        assertTrue(aviso.contains("café y beige"))
    }
}
