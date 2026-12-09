package com.vbecerra.armarioia.datos

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Textos y reglas de interfaz de la pantalla Hoy. Copia de Armario/docs/hoy.js y docs/lib/calendario.js.
 * (Qué outfits sugerir lo decide la Edge Function `sugerir`, no esto.)
 */
object ReglasHoy {

    /** ANIMOS en docs/hoy.js. */
    val ANIMOS = listOf("Con energía", "Tranqui", "Cansado/a", "Quiero verme elegante", "Quiero ir cómodo/a", "Con frío")

    /** Claves de PLANES en docs/lib/calendario.js (la ocasión y formalidad las aplica `sugerir`). */
    val PLANES = listOf("Universidad", "Oficina", "Reunión formal", "Día normal", "Cita", "Fiesta", "Casa", "Deporte")

    /** MOTIVOS en docs/hoy.js. */
    val MOTIVOS = listOf(
        "Muy formal", "Muy casual", "Me daría calor", "Me daría frío", "No me gustan los colores", "No combina", "Ya lo usé hace poco",
    )

    /** capa() en crearOutfit de docs/hoy.js. */
    fun capa(grupo: String): String = if (grupo in setOf("abrigo", "calzado", "accesorio")) grupo else "base"

    /** Icono de cada franja según la lluvia (cargarClima en docs/hoy.js). */
    fun icono(lluvia: Double): String = when {
        lluvia >= 60 -> "🌧️"
        lluvia >= 30 -> "🌦️"
        else -> "⛅"
    }

    /** Consejo corto bajo el clima (cargarClima en docs/hoy.js). */
    fun consejo(clima: Clima): String {
        val lluvia = clima.franjas.maxOfOrNull { it.lluviaProb } ?: clima.lluviaProb
        return when {
            lluvia >= 60 -> "Lleva algo para la lluvia: zapatos cerrados y una chaqueta que aguante agua."
            clima.tempMin < 12 -> "Hace frío temprano y en la noche: piensa en capas."
            else -> "Buen día para ir ligero, con una capa por si acaso."
        }
    }

    fun grados(v: Double) = "${v.roundToInt()}°"

    /** "Clima en Bogotá" (solo la ciudad, sin el país). */
    fun tituloClima(clima: Clima) = "Clima en ${clima.ciudad.substringBefore(',')}"

    /** "lunes, 8 de diciembre" (como toLocaleDateString('es-CO') de la web). */
    fun fechaLarga(fecha: String): String =
        LocalDate.parse(fecha).format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", Locale.forLanguageTag("es-CO")))

    /** "Por qué funciona: …" de cada sugerencia. */
    fun porQue(c: Candidato): String =
        if (c.razones.isEmpty()) "Combinación equilibrada para tu día." else "Por qué funciona: ${c.razones.joinToString(", ")}."

    /** Los 3 que se muestran: los que no se han descartado con "Otra opción" o "No me gusta". */
    fun visibles(candidatos: List<Candidato>, descartados: Set<Int>): List<Pair<Int, Candidato>> =
        candidatos.withIndex().filter { it.index !in descartados }.take(3).map { it.index to it.value }

    /** mensajeClaude() de docs/hoy.js: el día ya escrito, para Claude con el conector Armario. */
    fun mensajeClaude(fecha: String, plan: String?, animo: String?, saleDeNoche: Boolean, ciudad: String?, diaId: String?): String {
        val partes = mutableListOf("Usa mi conector Armario. Hoy ($fecha) voy a: ${plan ?: "mi día"}.")
        if (animo != null) partes += "Me siento: ${animo.lowercase(Locale.forLanguageTag("es"))}."
        if (saleDeNoche) partes += "Salgo de noche."
        if (!ciudad.isNullOrBlank()) partes += "Estoy en ${ciudad.trim()}."
        if (diaId != null) partes += "Ya registré el día (dia_id $diaId)."
        partes += "Mira mis prendas y sus fotos, revisa mi historial y propónme 2 o 3 outfits explicando por qué."
        return partes.joinToString(" ")
    }

    /** https://claude.ai/new?q=… */
    fun enlaceClaude(mensaje: String): String = "https://claude.ai/new?q=" + java.net.URLEncoder.encode(mensaje, "UTF-8").replace("+", "%20")
}
