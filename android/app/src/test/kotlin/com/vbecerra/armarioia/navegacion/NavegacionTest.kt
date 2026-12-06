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
        assertEquals(listOf(Hoy, Ajustes), Navegacion.pilaPara(Seccion.AJUSTES))
    }

    @Test
    fun `con el asistente abierto se marca la pestaña de abajo`() {
        assertEquals(Seccion.ARMAR, Navegacion.seccionActual(listOf(Hoy, Armar, Asistente)))
        assertEquals(Seccion.HOY, Navegacion.seccionActual(listOf(Hoy, Asistente)))
        assertEquals(Seccion.HOY, Navegacion.seccionActual(emptyList()))
    }
}
