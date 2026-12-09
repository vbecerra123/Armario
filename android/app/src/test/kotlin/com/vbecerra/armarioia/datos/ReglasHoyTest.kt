package com.vbecerra.armarioia.datos

import org.junit.Assert.assertEquals
import org.junit.Test

class ReglasHoyTest {

    private fun clima(min: Double, lluvias: List<Double>) = Clima(
        "Bogotá, Colombia", "2026-12-08", min, 20.0, lluvias.max(),
        lluvias.mapIndexed { i, l -> Franja(listOf("mañana", "tarde", "noche")[i], min, 20.0, l) },
    )

    @Test
    fun `listas iguales a la web`() {
        assertEquals(6, ReglasHoy.ANIMOS.size)
        assertEquals(listOf("Universidad", "Oficina", "Reunión formal", "Día normal", "Cita", "Fiesta", "Casa", "Deporte"), ReglasHoy.PLANES)
        assertEquals("Ya lo usé hace poco", ReglasHoy.MOTIVOS.last())
    }

    @Test
    fun `capa segun el grupo como crearOutfit`() {
        assertEquals("abrigo", ReglasHoy.capa("abrigo"))
        assertEquals("calzado", ReglasHoy.capa("calzado"))
        assertEquals("accesorio", ReglasHoy.capa("accesorio"))
        assertEquals("base", ReglasHoy.capa("superior"))
        assertEquals("base", ReglasHoy.capa("completo"))
    }

    @Test
    fun `icono y consejo segun lluvia y frio`() {
        assertEquals("🌧️", ReglasHoy.icono(60.0))
        assertEquals("🌦️", ReglasHoy.icono(30.0))
        assertEquals("⛅", ReglasHoy.icono(29.0))
        assertEquals(
            "Lluvia probable: 70% en la tarde. Elige calzado cerrado y una capa impermeable.",
            ReglasHoy.consejo(clima(15.0, listOf(10.0, 70.0, 0.0))),
        )
        assertEquals(
            "La mínima baja a 8°; una capa abrigada puede ser suficiente.",
            ReglasHoy.consejo(clima(8.0, listOf(10.0, 20.0, 0.0))),
        )
        assertEquals(
            "Se esperan 14°–20° y la lluvia no supera 20%; no necesitas sumar capas por precaución.",
            ReglasHoy.consejo(clima(14.0, listOf(10.0, 20.0, 0.0))),
        )
    }

    @Test
    fun `titulo del clima sin el pais y fecha larga en espanol`() {
        assertEquals("Clima en Bogotá", ReglasHoy.tituloClima(clima(10.0, listOf(0.0))))
        assertEquals("martes, 8 de diciembre", ReglasHoy.fechaLarga("2026-12-08"))
    }

    @Test
    fun `se muestran 3 y otra opcion trae la siguiente`() {
        val c = (0 until 9).map { Candidato(it.toDouble()) }
        assertEquals(listOf(0, 1, 2), ReglasHoy.visibles(c, emptySet()).map { it.first })
        assertEquals(listOf(0, 2, 3), ReglasHoy.visibles(c, setOf(1)).map { it.first })
        assertEquals(emptyList<Int>(), ReglasHoy.visibles(c, (0 until 9).toSet()).map { it.first })
    }

    @Test
    fun `por que funciona`() {
        assertEquals("Por qué funciona: colores que combinan, apto para cita.", ReglasHoy.porQue(Candidato(1.0, listOf("colores que combinan", "apto para cita"))))
        assertEquals("Combinación equilibrada para tu día.", ReglasHoy.porQue(Candidato(1.0)))
    }

    @Test
    fun `mensaje para Claude igual que la web`() {
        assertEquals(
            "Usa mi conector Armario. Hoy (2026-12-08) voy a: Oficina. Me siento: quiero verme elegante. Salgo de noche. " +
                "Estoy en Medellín. Ya registré el día (dia_id abc). " +
                "Mira mis prendas y sus fotos, revisa mi historial y propónme 2 o 3 outfits explicando por qué.",
            ReglasHoy.mensajeClaude("2026-12-08", "Oficina", "Quiero verme elegante", true, " Medellín ", "abc"),
        )
        assertEquals(
            "https://claude.ai/new?q=Hola%20%C3%A1",
            ReglasHoy.enlaceClaude("Hola á"),
        )
    }
}
