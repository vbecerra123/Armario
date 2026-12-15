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

    @Test fun `aviso de la manana con la pinta ya puesta`() {
        val r = ResumenDia(fecha = "2026-12-10", pinta = "Armada por mí", prendas = listOf("Jean"), puesta = true)
        assertEquals("Ya registraste tu pinta de hoy" to "Armada por mí: Jean.", ReglasAviso.avisoManana(r))
    }

    // ------------------------------------------------------------------ qué pinta muestra el widget
    private fun outfit(id: String, nombre: String = "") = OutfitPlaneado(id, nombre)
    private fun planeada(id: String, nombre: String = "", momento: String? = null) = PintaPlaneada("p-$id", momento, outfit(id, nombre))
    private fun puesta(id: String, nombre: String = "") = PintaPuesta("u-$id", outfit(id, nombre))

    @Test fun `sin nada para hoy el widget pregunta que te pones`() {
        assertNull(ReglasAviso.pintaDelWidget(LoDeHoy()))
    }

    @Test fun `una pinta puesta sin planear sale en el widget`() {
        // El error que se reportó: "Me la pongo hoy" desde Armar o Mis pintas no salía en el widget.
        val p = ReglasAviso.pintaDelWidget(LoDeHoy(puestas = listOf(puesta("a", "Armada por mí"))))!!
        assertEquals("Armada por mí", p.nombre)
        assertTrue(p.puesta)
        assertEquals(0, p.otras)
    }

    @Test fun `solo planeada sale como tu pinta, sin marcar`() {
        val p = ReglasAviso.pintaDelWidget(LoDeHoy(planeadas = listOf(planeada("a", "Oficina"), planeada("b"))))!!
        assertEquals("Oficina", p.nombre)
        assertFalse(p.puesta)
        assertEquals(1, p.otras)
    }

    @Test fun `con dos planeadas muestra la que te pusiste, no la otra`() {
        val lo = LoDeHoy(
            planeadas = listOf(planeada("a", "Oficina"), planeada("b", "Cena", momento = "Cena con Ana · 8:00 p. m.")),
            puestas = listOf(puesta("b", "Cena")),
        )
        val p = ReglasAviso.pintaDelWidget(lo)!!
        assertEquals("Cena con Ana · 8:00 p. m.", p.nombre)
        assertEquals("b", p.outfit.id)
        assertTrue(p.puesta)
        assertEquals(1, p.otras)
    }

    @Test fun `sin nombre la pinta se llama tu pinta`() {
        assertEquals("Tu pinta", ReglasAviso.pintaDelWidget(LoDeHoy(puestas = listOf(puesta("a"))))!!.nombre)
    }

    @Test fun `lo puesto sin planear no repite ni incluye lo planeado`() {
        val lo = LoDeHoy(
            planeadas = listOf(planeada("a")),
            puestas = listOf(puesta("a"), puesta("b"), puesta("b")),
        )
        assertEquals(listOf("b"), lo.puestasSinPlan.map { it.outfits!!.id })
        assertEquals(setOf("a", "b"), lo.idsPuestas)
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
