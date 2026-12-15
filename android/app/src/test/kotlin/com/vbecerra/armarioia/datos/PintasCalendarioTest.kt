package com.vbecerra.armarioia.datos

import com.vbecerra.armarioia.ui.armar.Eleccion
import com.vbecerra.armarioia.ui.armar.PasosArmar
import com.vbecerra.armarioia.ui.armar.ReglasArmar
import com.vbecerra.armarioia.ui.calendario.EstadoCalendario
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PintasCalendarioTest {

    private fun prenda(id: String, grupo: String, estado: String? = "disponible") =
        CapaPrenda(if (grupo in setOf("abrigo", "calzado", "accesorio")) grupo else "base",
            PrendaDePinta(id, "p$id", estado = estado, categorias = CategoriaGrupo("cat", grupo)))

    private fun pinta(id: String, origen: String = "ia", favorito: Boolean = false, usos: List<String> = emptyList(), prendas: List<CapaPrenda> = listOf(prenda("1", "superior"))) =
        Pinta(id, "Pinta $id", origen, favorito, "2026-12-08T15:00:00+00:00", null, usos.map { FechaUso(it) }, emptyList(), prendas)

    @Test
    fun `el dia en que te pusiste algo sin planear tiene miniatura en el calendario`() {
        fun outfit(id: String, foto: String) =
            OutfitCal(id, "Pinta $id", null, listOf(CapaPrenda("base", PrendaDePinta("p$id", "Prenda $id", fotoPath = foto))))
        val e = EstadoCalendario(
            hoy = "2026-12-14", elegido = "2026-12-14",
            planeadas = listOf(PlaneadaCal("pl", "2026-12-15", outfits = outfit("a", "fa.jpg"))),
            usadas = listOf(UsoCal("u", "2026-12-14", outfit("b", "fb.jpg"))),
            urls = mapOf("fa.jpg" to "https://a", "fb.jpg" to "https://b"),
        )
        assertEquals("https://b", e.miniatura("2026-12-14")) // antes: null, solo un punto de 6 dp
        assertEquals("https://a", e.miniatura("2026-12-15"))
        assertNull(e.miniatura("2026-12-16"))
        // Si ese día también hay una planeada, manda la planeada (como la web).
        val conAmbas = e.copy(planeadas = e.planeadas + PlaneadaCal("pl2", "2026-12-14", outfits = outfit("a", "fa.jpg")))
        assertEquals("https://a", conAmbas.miniatura("2026-12-14"))
    }

    @Test
    fun `mis pintas lista las armadas, favoritas o usadas`() {
        val todas = listOf(
            pinta("a", origen = "manual"), pinta("b", favorito = true), pinta("c", usos = listOf("2026-12-01")),
            pinta("d"), // sugerencia rechazada: no se lista
            pinta("e", origen = "manual", prendas = emptyList()), // sin prendas: no se lista
        )
        assertEquals(listOf("a", "b", "c"), ReglasPintas.tuyas(todas).map { it.id })
        assertEquals(listOf("b"), ReglasPintas.filtrar(ReglasPintas.tuyas(todas), "favoritas").map { it.id })
        assertEquals(listOf("a"), ReglasPintas.filtrar(ReglasPintas.tuyas(todas), "manual").map { it.id })
        assertEquals(listOf("c"), ReglasPintas.filtrar(ReglasPintas.tuyas(todas), "usadas").map { it.id })
    }

    @Test
    fun `prendas en orden de capas y aviso de no disponibles`() {
        val p = pinta("x", prendas = listOf(prenda("z", "calzado"), prenda("a", "abrigo", "lavanderia"), prenda("b", "superior")))
        assertEquals(listOf("b", "a", "z"), p.prendas.map { it.id })
        assertEquals("⚠️ No disponible ahora: pa (lavanderia).", ReglasPintas.avisoNoDisponibles(p))
        assertNull(ReglasPintas.avisoNoDisponibles(pinta("y")))
    }

    @Test
    fun `meta y subtitulo de mis pintas`() {
        assertEquals("Armada por ti · 8 dic 2026 · Usada 2 veces (última: 5 dic)",
            ReglasPintas.meta(pinta("m", origen = "manual", usos = listOf("2026-12-01", "2026-12-05"))))
        assertEquals("Sugerida por la IA · 8 dic 2026 · Aún no la has usado", ReglasPintas.meta(pinta("n")))
        assertEquals("1 pinta guardada", ReglasPintas.subtitulo(1))
        assertEquals("Aún no tienes pintas guardadas", ReglasPintas.subtitulo(0))
    }

    @Test
    fun `el mes va de lunes a domingo`() {
        val (desde, hasta) = ReglasCalendario.rango(YearMonth.of(2026, 12)) // 1 de diciembre de 2026 es martes
        assertEquals(LocalDate.of(2026, 11, 30), desde)
        assertEquals(LocalDate.of(2027, 1, 3), hasta)
        assertEquals(35, ReglasCalendario.dias(YearMonth.of(2026, 12)).size)
        assertEquals("diciembre de 2026", ReglasCalendario.tituloMes(YearMonth.of(2026, 12)))
        assertEquals("martes, 8 de diciembre · hoy", ReglasCalendario.tituloDia("2026-12-08", "2026-12-08"))
        assertEquals("Hoy", ReglasCalendario.etiquetaPronostico("2026-12-08", "2026-12-08"))
        assertEquals("Mié 9", ReglasCalendario.etiquetaPronostico("2026-12-09", "2026-12-08"))
    }

    @Test
    fun `clasifica eventos del calendario para sugerir el plan`() {
        assertEquals("Reunión formal", ReglasCalendario.planDeEvento("Boda de Ana"))
        assertEquals("Oficina", ReglasCalendario.planDeEvento("Reunión con el equipo"))
        assertEquals("Fiesta", ReglasCalendario.planDeEvento("Cumpleaños de Ana"))
        assertEquals("Cita", ReglasCalendario.planDeEvento("Cita para cenar"))
        assertEquals("Deporte", ReglasCalendario.planDeEvento("Entrenamiento"))
        assertEquals("Universidad", ReglasCalendario.planDeEvento("Clase en el campus"))
        assertEquals("Oficina", ReglasCalendario.planDeEvento("Día de trabajo"))
        assertNull(ReglasCalendario.planDeEvento("Recordatorio"))
    }

    @Test
    fun `collage como vista js`() {
        assertEquals(1 to 1, Collage.cuadricula(1))
        assertEquals(2 to 2, Collage.cuadricula(3))
        assertEquals(2 to 2, Collage.cuadricula(4))
        assertEquals(3 to 2, Collage.cuadricula(5))
        val orden = Collage.ordenar(listOf(
            PiezaPinta("calzado", "z", emptyList(), null), PiezaPinta("superior", "s", emptyList(), null),
            PiezaPinta("abrigo", "a", emptyList(), null), PiezaPinta("inferior", "i", emptyList(), null),
        ))
        assertEquals(listOf("a", "s", "i", "z"), orden.map { it.nombre })
    }

    @Test
    fun `armar con vestido no tiene paso abajo`() {
        val vestido = PrendaArmar("v", "Vestido", grupo = "completo")
        val e = Eleccion(superior = vestido, inferior = PrendaArmar("j", "Jean", grupo = "inferior"))
        assertTrue(e.esCompleto)
        assertEquals(listOf("v"), e.prendas.map { it.id }) // el jean no cuenta con vestido
        assertTrue(e.puedeResumen)
        assertEquals(listOf("superior", "abrigo", "calzado", "accesorio"), PasosArmar.activos(true).map { it.id })
        assertFalse(Eleccion(superior = PrendaArmar("c", "Camisa", grupo = "superior")).puedeResumen)
    }

    @Test
    fun `textos de armar`() {
        assertEquals("hoy", ReglasArmar.nombreDia("2026-12-08", "2026-12-08"))
        assertEquals("el miércoles, 9 dic", ReglasArmar.nombreDia("2026-12-09", "2026-12-08"))
        assertEquals("📅 Para el miércoles, 9 dic · Reunión · 9:00 (oficina)",
            ReglasArmar.textoPara(ParaDia("2026-12-09", "Reunión · 9:00", null, "Oficina"), "2026-12-08"))
        assertEquals("Va bien:\n• uno", ReglasArmar.textoPlano("Va **bien**:\n- uno"))
    }
}
