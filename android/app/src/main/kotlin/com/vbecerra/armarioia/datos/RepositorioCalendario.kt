package com.vbecerra.armarioia.datos

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put

@Serializable
data class OutfitCal(
    val id: String,
    val nombre: String = "",
    @SerialName("vista_path") val vistaPath: String? = null,
    @SerialName("outfit_prendas") val outfitPrendas: List<CapaPrenda> = emptyList(),
) {
    private val ordenCapa get() = mapOf("base" to 0, "abrigo" to 1, "calzado" to 2, "accesorio" to 3)
    val prendas: List<PrendaDePinta>
        get() = outfitPrendas.filter { it.prendas != null }.sortedBy { ordenCapa[it.capa] ?: 9 }.map { it.prendas!! }
}

@Serializable
data class PlaneadaCal(
    val id: String,
    val fecha: String,
    val momento: String? = null,
    @SerialName("evento_id") val eventoId: String? = null,
    val outfits: OutfitCal? = null,
)

@Serializable
data class UsoCal(val id: String, val fecha: String, val outfits: OutfitCal? = null)

/** Calendario: pintas planeadas (pintas_planeadas) y usadas (usos) de las semanas visibles del mes. */
class RepositorioCalendario(
    private val supabase: SupabaseClient,
    private val armario: RepositorioArmario,
    private val funciones: ClienteIA,
    private val googleCalendar: ServicioGoogleCalendar,
    /** Avisa que cambió "lo de hoy" (pinta puesta o quitada), para refrescar el widget. */
    private val alCambiarHoy: () -> Unit = {},
) {

    private val json = Json { ignoreUnknownKeys = true }

    // categoria y grupo no son columnas de prendas: vienen de la tabla categorias (como OUTFIT en docs/calendario.js)
    private val outfit = "id, nombre, vista_path, outfit_prendas(capa, prendas(id, nombre, colores, foto_path, categorias(nombre, grupo)))"

    suspend fun mes(desde: String, hasta: String): Pair<List<PlaneadaCal>, List<UsoCal>> {
        val planeadas = supabase.from("pintas_planeadas").select(Columns.raw("id, fecha, momento, evento_id, outfits($outfit)")) {
            filter { gte("fecha", desde); lte("fecha", hasta) }
            order("creado", Order.ASCENDING)
        }.decodeList<PlaneadaCal>()
        val usadas = supabase.from("usos").select(Columns.raw("id, fecha, outfits($outfit)")) {
            filter { gte("fecha", desde); lte("fecha", hasta) }
            order("creado", Order.ASCENDING)
        }.decodeList<UsoCal>()
        return planeadas to usadas
    }

    suspend fun firmar(rutas: List<String>) = armario.firmar(rutas)

    /** Cuenta con sesión (para atar la conexión con Google Calendar a esa cuenta). */
    fun usuarioId(): String? = supabase.auth.currentUserOrNull()?.id

    suspend fun eventosGoogle(token: String, desde: String, hasta: String): List<EventoGoogle> =
        googleCalendar.eventos(token, desde, hasta)

    /** Pronóstico de los próximos siete días en la ubicación del perfil, igual que el análisis de pintas. */
    suspend fun pronosticoSemana(): List<Clima> {
        val r = funciones.llamar(
            "sugerir",
            buildJsonObject { put("solo_clima_semana", true) },
            falla = "No pude consultar el pronóstico de la semana.",
        )
        val datos = r["pronosticos"]?.jsonArray
            ?: throw ErrorIA("La función `sugerir` del servidor no incluye el pronóstico semanal. Despliega su versión actualizada y vuelve a intentar.")
        return datos.map { json.decodeFromJsonElement(Clima.serializer(), it) }
    }

    /** "Me la pongo hoy". False si esa pinta ya estaba registrada hoy (no se cuenta dos veces). */
    suspend fun ponerHoy(outfitId: String): Boolean = supabase.registrarPuestaHoy(outfitId).also { alCambiarHoy() }

    /** "Quitar del día": la pinta sigue en Mis pintas. */
    suspend fun quitar(planeadaId: String) {
        supabase.from("pintas_planeadas").delete { filter { eq("id", planeadaId) } }
        alCambiarHoy()
    }
}

/** Fechas del mes (rango() en docs/calendario.js), probadas con pruebas unitarias. */
object ReglasCalendario {
    val DIAS_SEMANA = listOf("L", "M", "M", "J", "V", "S", "D")
    private val es = java.util.Locale.forLanguageTag("es-CO")
    private val pistas = listOf(
        "Reunión formal" to Regex("\\b(entrevista|sustentacion|presentacion|comite|junta directiva|cliente|clientes|boda|matrimonio|grado|graduacion|gala|misa|funeral|velorio)\\b"),
        "Deporte" to Regex("\\b(gym|gimnasio|futbol|partido|yoga|correr|running|entreno|entrenamiento|pilates|natacion|crossfit|bici|ciclismo|tenis|baloncesto|spinning|caminata)\\b"),
        "Fiesta" to Regex("\\b(fiesta|rumba|cumple|cumpleanos|concierto|discoteca|farra|despedida|parche|integracion)\\b"),
        "Cita" to Regex("\\b(cita|date|cena|almuerzo|brunch|aniversario)\\b"),
        "Universidad" to Regex("\\b(clase|clases|universidad|u|parcial|examen|quiz|taller|laboratorio|lab|catedra|seminario|curso|colegio|tutoria|monitoria)\\b"),
        "Oficina" to Regex("\\b(reunion|meeting|oficina|trabajo|standup|daily|sync|sprint|1:1|one on one|llamada|call|turno)\\b"),
    )

    fun planDeEvento(titulo: String): String? {
        val texto = java.text.Normalizer.normalize(titulo.lowercase(es), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return pistas.firstOrNull { (_, patron) -> patron.containsMatchIn(texto) }?.first
    }

    /** Del primer lunes visible al último domingo visible del mes. */
    fun rango(mes: YearMonth): Pair<LocalDate, LocalDate> {
        val primero = mes.atDay(1)
        val desde = primero.minusDays((primero.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())
        val ultimo = mes.atEndOfMonth()
        val hasta = ultimo.plusDays((DayOfWeek.SUNDAY.value - ultimo.dayOfWeek.value).toLong())
        return desde to hasta
    }

    fun dias(mes: YearMonth): List<LocalDate> {
        val (desde, hasta) = rango(mes)
        return generateSequence(desde) { it.plusDays(1) }.takeWhile { !it.isAfter(hasta) }.toList()
    }

    /** "diciembre de 2026" */
    fun tituloMes(mes: YearMonth): String =
        mes.format(java.time.format.DateTimeFormatter.ofPattern("MMMM 'de' yyyy", es))

    /** "martes, 8 de diciembre · hoy" */
    fun tituloDia(dia: String, hoy: String): String =
        LocalDate.parse(dia).format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", es)) + if (dia == hoy) " · hoy" else ""

    fun etiquetaPronostico(dia: String, hoy: String): String =
        if (dia == hoy) "Hoy" else LocalDate.parse(dia)
            .format(java.time.format.DateTimeFormatter.ofPattern("EEE d", es))
            .replaceFirstChar { it.titlecase(es) }
}
