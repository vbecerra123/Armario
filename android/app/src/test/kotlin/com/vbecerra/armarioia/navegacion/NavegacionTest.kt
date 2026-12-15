package com.vbecerra.armarioia.navegacion

import org.junit.Assert.assertEquals
import org.junit.Test

class NavegacionTest {

    @Test
    fun `las pestañas siguen el orden de la web sin el asistente`() {
        assertEquals(listOf("Hoy", "Calendario", "Armar", "Armario", "Ajustes"), Seccion.entries.map { it.nombre })
    }

    @Test
    fun `hoy queda siempre en la base de la pila`() {
        assertEquals(listOf(Hoy), Navegacion.pilaPara(Seccion.HOY))
        assertEquals(listOf(Hoy, MiArmario), Navegacion.pilaPara(Seccion.ARMARIO))
        assertEquals(listOf(Hoy, Armar(fecha = "2026-12-09")), Navegacion.pilaPara(Seccion.ARMAR, Armar(fecha = "2026-12-09")))
    }

    @Test
    fun `con el asistente abierto se marca la pestaña de abajo`() {
        assertEquals(Seccion.ARMAR, Navegacion.seccionActual(listOf(Hoy, Armar(), Asistente())))
        assertEquals(Seccion.HOY, Navegacion.seccionActual(listOf(Hoy, Asistente("hola"))))
        assertEquals(Seccion.HOY, Navegacion.seccionActual(emptyList()))
    }

    @Test
    fun `una pestaña abierta con datos se sigue marcando`() {
        assertEquals(Seccion.CALENDARIO, Navegacion.seccionActual(listOf(Hoy, Calendario("2026-12-09"))))
        assertEquals(Seccion.ARMAR, Navegacion.seccionActual(listOf(Hoy, Armar(elegirPara = "2026-12-09", pestana = 1))))
        assertEquals(Seccion.AJUSTES, Navegacion.seccionActual(listOf(Hoy, Ajustes, Historial)))
    }

    @Test
    fun `lo que se abre desde Mas marca la pestaña de abajo, no Ajustes`() {
        assertEquals(Seccion.HOY, Navegacion.seccionActual(listOf(Hoy, Mas, Historial)))
        assertEquals(Seccion.CALENDARIO, Navegacion.seccionActual(listOf(Hoy, Calendario(), Mas, Historial)))
    }
}
