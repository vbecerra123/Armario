package com.vbecerra.armarioia.datos

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import java.net.URLEncoder
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

val ALCANCES_GOOGLE_CALENDAR = listOf(
    "https://www.googleapis.com/auth/calendar.events.readonly",
    "https://www.googleapis.com/auth/calendar.calendarlist.readonly",
)

data class EventoGoogle(
    val id: String,
    val titulo: String,
    val fecha: String,
    val hora: String,
    val todoElDia: Boolean,
    val inicio: String,
    val color: String?,
) {
    val etiqueta: String get() = "$titulo · ${if (todoElDia) "todo el día" else hora}"
}

class TokenGoogleVencido : Exception("Tu conexión con Google venció. Vuelve a conectar Google Calendar.")

/** Lee eventos de calendarios seleccionados. No persiste tokens ni eventos. */
class ServicioGoogleCalendar {
    private val http = HttpClient(OkHttp) {
        expectSuccess = false
        install(HttpTimeout) {
            requestTimeoutMillis = 30_000
            connectTimeoutMillis = 15_000
        }
    }
    private val json = Json { ignoreUnknownKeys = true }
    private val zona = ZoneId.of("America/Bogota")
    private val horaFormato = DateTimeFormatter.ofPattern("H:mm", Locale.forLanguageTag("es-CO"))

    suspend fun eventos(token: String, desde: String, hasta: String): List<EventoGoogle> {
        val calendarios = pedir(
            "https://www.googleapis.com/calendar/v3/users/me/calendarList",
            token,
            listOf("minAccessRole" to "reader", "fields" to "items(id,summary,selected,primary,backgroundColor)"),
        ).objeto()["items"]?.jsonArray.orEmpty()
            .map { it.jsonObject }
            .filter { it["selected"]?.jsonPrimitive?.content == "true" || it["primary"]?.jsonPrimitive?.content == "true" }
            .take(15)

        val eventos = mutableListOf<EventoGoogle>()
        val finExclusivo = LocalDate.parse(hasta).plusDays(1).toString()
        for (calendario in calendarios) {
            val calendarioId = calendario["id"]?.jsonPrimitive?.content ?: continue
            var pagina: String? = null
            do {
                val parametros = mutableListOf(
                    "timeMin" to "${desde}T00:00:00-05:00",
                    "timeMax" to "${finExclusivo}T00:00:00-05:00",
                    "timeZone" to zona.id,
                    "singleEvents" to "true",
                    "orderBy" to "startTime",
                    "maxResults" to "250",
                    "fields" to "items(id,summary,start,end,status,eventType),nextPageToken",
                )
                pagina?.let { parametros += "pageToken" to it }
                val respuesta = pedir(
                    "https://www.googleapis.com/calendar/v3/calendars/${codificar(calendarioId)}/events",
                    token,
                    parametros,
                )
                val color = calendario["backgroundColor"]?.jsonPrimitive?.content
                respuesta.objeto()["items"]?.jsonArray.orEmpty().forEach { item ->
                    val evento = item.jsonObject
                    if (evento["status"]?.jsonPrimitive?.content == "cancelled") return@forEach
                    if (evento["eventType"]?.jsonPrimitive?.content in setOf("workingLocation", "outOfOffice")) return@forEach
                    val id = evento["id"]?.jsonPrimitive?.content ?: return@forEach
                    val titulo = evento["summary"]?.jsonPrimitive?.content?.take(120) ?: "(sin título)"
                    val inicio = evento["start"]?.jsonObject ?: return@forEach
                    val fin = evento["end"]?.jsonObject
                    val fechaDia = inicio["date"]?.jsonPrimitive?.content
                    if (fechaDia != null) {
                        val finDia = fin?.get("date")?.jsonPrimitive?.content ?: LocalDate.parse(fechaDia).plusDays(1).toString()
                        var dia = LocalDate.parse(fechaDia)
                        val ultimo = LocalDate.parse(finDia)
                        while (dia.isBefore(ultimo)) {
                            val fecha = dia.toString()
                            if (fecha >= desde && fecha <= hasta) {
                                eventos += EventoGoogle("$calendarioId:$id".take(300), titulo, fecha, "", true, "${fecha}T00:00", color)
                            }
                            dia = dia.plusDays(1)
                        }
                    } else {
                        val fechaHora = inicio["dateTime"]?.jsonPrimitive?.content ?: return@forEach
                        val fecha = OffsetDateTime.parse(fechaHora).atZoneSameInstant(zona)
                        val fechaTexto = fecha.toLocalDate().toString()
                        if (fechaTexto in desde..hasta) {
                            eventos += EventoGoogle(
                                "$calendarioId:$id".take(300),
                                titulo,
                                fechaTexto,
                                fecha.format(horaFormato),
                                false,
                                fecha.toInstant().toString(),
                                color,
                            )
                        }
                    }
                }
                pagina = respuesta.objeto()["nextPageToken"]?.jsonPrimitive?.content
            } while (pagina != null)
        }
        return eventos.sortedWith(compareBy<EventoGoogle> { it.fecha }.thenBy { if (it.todoElDia) "" else it.inicio })
    }

    private suspend fun pedir(url: String, token: String, parametros: List<Pair<String, String>>) =
        http.get(url) {
            header("Authorization", "Bearer $token")
            url { parametros.forEach { (clave, valor) -> parameter(clave, valor) } }
        }.let { respuesta ->
            when {
                respuesta.status.value == 401 -> throw TokenGoogleVencido()
                respuesta.status.value == 403 -> throw IllegalStateException("Google no permite leer el calendario. Revisa los permisos y Google Calendar API.")
                !respuesta.status.isSuccess() -> throw IllegalStateException("Google Calendar respondió ${respuesta.status.value}.")
                else -> json.parseToJsonElement(respuesta.bodyAsText())
            }
        }

    private fun kotlinx.serialization.json.JsonElement.objeto(): JsonObject = jsonObject

    private fun codificar(valor: String): String = URLEncoder.encode(valor, Charsets.UTF_8.name())
}
