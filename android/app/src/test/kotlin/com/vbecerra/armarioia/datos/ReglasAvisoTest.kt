package com.vbecerra.armarioia.datos

import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReglasAvisoTest {

    private val clima = Clima(
        ciudad = "Bogotá, Colombia", fecha = "2026-12-10",
        tempMin = 13.6, tempMax = 21.6, lluviaProb = 60.0,
    )

    @Test fun `el aviso es hoy si la hora aun no pasa`() {
        val ahora = LocalDateTime.of(2026, 12, 10, 5, 0)
        assertEquals(Duration.ofMinutes(90), ReglasAviso.retraso(ahora, LocalTime.of(6, 30)))
    }

    @Test fun `si la hora ya paso, el aviso es manana (cruza la medianoche)`() {
        val ahora = LocalDateTime.of(2026, 12, 10, 23, 0)
        assertEquals(Duration.ofMinutes(450), ReglasAviso.retraso(ahora, LocalTime.of(6, 30)))
    }

    @Test fun `justo a la hora cuenta como ya pasada`() {
        val ahora = LocalDateTime.of(2026, 12, 10, 6, 30)
        assertEquals(Duration.ofHours(24), ReglasAviso.retraso(ahora, LocalTime.of(6, 30)))
    }

    @Test fun `hora mal escrita usa la de por defecto`() {
        assertEquals(LocalTime.of(7, 5), ReglasAviso.leerHora("07:05"))
        assertEquals(ReglasAviso.HORA_MANANA, ReglasAviso.leerHora("mañana"))
        assertEquals(ReglasAviso.HORA_MANANA, ReglasAviso.leerHora(null))
    }

    @Test fun `clima corto redondea`() {
        assertEquals("14°–22° · lluvia 60 %", ReglasAviso.climaCorto(clima))
    }

    @Test fun `lista de prendas en espanol`() {
        assertEquals("", ReglasAviso.listaPrendas(emptyList()))
        assertEquals("Jean", ReglasAviso.listaPrendas(listOf("Jean")))
        assertEquals("Jean y tenis", ReglasAviso.listaPrendas(listOf("Jean", "tenis")))
        assertEquals("Jean, camisa, saco y tenis (+1)", ReglasAviso.listaPrendas(listOf("Jean", "camisa", "saco", "tenis", "reloj")))
    }

    @Test fun `aviso de la manana con pinta planeada`() {
        val r = ResumenDia(fecha = "2026-12-10", clima = clima, pinta = "Reunión", prendas = listOf("Jean", "camisa"))
        val (titulo, texto) = ReglasAviso.avisoManana(r)
        assertEquals("Tu pinta lista para hoy", titulo)
        assertEquals("Bogotá: 14°–22° · lluvia 60 %. Reunión: Jean y camisa.", texto)
    }

    @Test fun `aviso de la manana sin pinta ni clima`() {
        val (titulo, texto) = ReglasAviso.avisoManana(ResumenDia(fecha = "2026-12-10"))
        assertEquals("¿Qué te pones hoy?", titulo)
        assertEquals("Toca para ver sugerencias.", texto)
    }

    @Test fun `aviso de la noche solo si no hay nada planeado`() {
        assertNull(ReglasAviso.avisoNoche(hayPintaManana = true))
        assertTrue(ReglasAviso.avisoNoche(hayPintaManana = false) != null)
    }

    @Test fun `el resumen vence al cambiar de dia`() {
        assertTrue(ReglasAviso.vencido(null, "2026-12-10"))
        assertTrue(ReglasAviso.vencido(ResumenDia(fecha = "2026-12-09"), "2026-12-10"))
        assertFalse(ReglasAviso.vencido(ResumenDia(fecha = "2026-12-10"), "2026-12-10"))
    }
}
