package com.vbecerra.armarioia.datos

import com.vbecerra.armarioia.BuildConfig
import com.vbecerra.armarioia.avisos.Avisos
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Dirección de la web: allí se pone la nueva contraseña y se confirma el correo (la app no usa enlaces profundos). */
const val URL_WEB = "https://vbecerra123.github.io/Armario/"

/** Dependencias de la app, creadas una sola vez en [com.vbecerra.armarioia.ArmarioApp]. */
class Contenedor(contexto: android.content.Context) {
    val supabase: SupabaseClient = createSupabaseClient(
        supabaseUrl = BuildConfig.SUPABASE_URL,
        supabaseKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY,
    ) {
        install(Auth) {
            // Valores por defecto, explícitos a propósito: la sesión se guarda en el teléfono,
            // se carga sola al abrir la app y el token se renueva solo.
            autoLoadFromStorage = true
            alwaysAutoRefresh = true
        }
        install(Postgrest)
        install(Storage)
    }

    private val app = contexto.applicationContext

    /**
     * Cuántas veces cambió "lo de hoy" (pinta puesta, planeada o quitada) en esta sesión, desde cualquier
     * pantalla. Hoy y Calendario lo comparan al volver a verse para recargarse; el widget se refresca al momento.
     */
    private val _cambiosHoy = MutableStateFlow(0)
    val cambiosHoy: StateFlow<Int> = _cambiosHoy.asStateFlow()

    private val alCambiarHoy: () -> Unit = {
        _cambiosHoy.update { it + 1 }
        Avisos.actualizarWidget(app)
    }

    val armario = RepositorioArmario(supabase)

    private val clienteFunciones = ClienteIA(supabase)
    val ia: ServicioIA = clienteFunciones

    val hoy = RepositorioHoy(supabase, clienteFunciones, armario, alCambiarHoy)

    val pintas = RepositorioPintas(supabase, clienteFunciones, armario, alCambiarHoy)

    val vista = RepositorioVista(supabase, clienteFunciones)

    private val googleCalendar = ServicioGoogleCalendar()
    val calendario = RepositorioCalendario(supabase, armario, clienteFunciones, googleCalendar, alCambiarHoy)

    val asistente = RepositorioAsistente(supabase, clienteFunciones, armario)

    val ajustes = RepositorioAjustes(supabase, clienteFunciones, armario)

    val preferencias = Preferencias(contexto.applicationContext)

    val sesion: Sesion = SesionSupabase(supabase, alSalir = { armario.limpiar(); asistente.limpiar() })

    /** Resumen del día para el widget y el aviso de la mañana. */
    val resumenDia = ServicioResumenDia(app, hoy, sesion, ia)

    /** Fase 12: cifras del armario, prendas olvidadas y para soltar. */
    val estadisticas = RepositorioEstadisticas(supabase, armario)

    /** Fase 13: "¿Me lo compro?", huecos y lista de deseos. */
    val deseos = RepositorioDeseos(supabase, clienteFunciones, armario)

    /** Fase 16: viajes y su maleta. */
    val viajes = RepositorioViajes(supabase, clienteFunciones, armario, alCambiarHoy)

    /** Fase 17: retos y rachas. */
    val retos = RepositorioRetos(supabase, armario, estadisticas)
}
