package com.vbecerra.armarioia.datos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArmarioTest {

    private fun prenda(id: String, grupo: String) = Prenda(id, "p$id", 1, "cat", grupo)

    @Test
    fun `filtra por grupo y todo muestra todas`() {
        val lista = listOf(prenda("1", "superior"), prenda("2", "inferior"), prenda("3", "superior"))
        assertEquals(3, ReglasArmario.filtrar(lista, "todo").size)
        assertEquals(listOf("1", "3"), ReglasArmario.filtrar(lista, "superior").map { it.id })
        assertEquals(emptyList<Prenda>(), ReglasArmario.filtrar(lista, "calzado"))
    }

    @Test
    fun `valida con los mismos textos que la web`() {
        assertEquals("Ponle un nombre a la prenda.", ReglasArmario.validar("  ", 1, listOf("azul")))
        assertEquals("Elige el tipo de prenda.", ReglasArmario.validar("Jean", null, listOf("azul")))
        assertEquals("Marca al menos un color.", ReglasArmario.validar("Jean", 1, emptyList()))
        assertNull(ReglasArmario.validar("Jean", 1, listOf("azul")))
    }

    @Test
    fun `el primer color marcado es el principal`() {
        var c = ReglasArmario.alternarColor(emptyList(), "azul")
        c = ReglasArmario.alternarColor(c, "blanco")
        assertEquals(listOf("azul", "blanco"), c)
        c = ReglasArmario.alternarColor(c, "azul")
        assertEquals(listOf("blanco"), c)
    }

    @Test
    fun `otro color se agrega en minusculas y sin repetir`() {
        assertEquals(listOf("azul", "fucsia"), ReglasArmario.agregarOtroColor(listOf("azul"), "  Fucsia "))
        assertEquals(listOf("azul"), ReglasArmario.agregarOtroColor(listOf("azul"), "AZUL"))
        assertEquals(listOf("azul"), ReglasArmario.agregarOtroColor(listOf("azul"), "   "))
    }

    @Test
    fun `subtitulo con apodo o correo y plural`() {
        assertEquals("Hola, Ana · 1 prenda", ReglasArmario.subtitulo("Ana", 1, "a@b.co"))
        assertEquals("Hola, a@b.co · 3 prendas", ReglasArmario.subtitulo(" ", 3, "a@b.co"))
    }

    @Test
    fun `reduce a 1280 px sin agrandar`() {
        assertEquals(1280 to 960, ProcesadorFotos.tamanoReducido(4000, 3000))
        assertEquals(960 to 1280, ProcesadorFotos.tamanoReducido(3000, 4000))
        assertEquals(800 to 600, ProcesadorFotos.tamanoReducido(800, 600))
    }

    @Test
    fun `muestreo deja al menos 1280 px en el lado largo`() {
        assertEquals(2, ProcesadorFotos.muestreo(4000, 3000)) // 4000/2 = 2000 ≥ 1280; /4 = 1000 < 1280
        assertEquals(1, ProcesadorFotos.muestreo(1500, 1000))
        assertEquals(4, ProcesadorFotos.muestreo(6000, 4000))
    }

    @Test
    fun `catalogos iguales a la web`() {
        assertEquals(26, Catalogos.COLORES.size)
        assertEquals("negro", Catalogos.COLORES.first().first)
        assertEquals("Smart casual", Catalogos.FORMALIDAD[3])
        assertEquals("Muy abrigada", Catalogos.CALIDEZ[5])
        assertEquals("Vestidos y enterizos", Catalogos.GRUPOS.toMap()["completo"])
        assertNull(Catalogos.etiquetaEstado("disponible"))
        assertEquals("Lavandería", Catalogos.etiquetaEstado("lavanderia"))
    }
}
