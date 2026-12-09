package com.vbecerra.armarioia.datos

import com.vbecerra.armarioia.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage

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

    val armario = RepositorioArmario(supabase)

    private val clienteFunciones = ClienteIA(supabase)
    val ia: ServicioIA = clienteFunciones

    val hoy = RepositorioHoy(supabase, clienteFunciones, armario)

    val pintas = RepositorioPintas(supabase, clienteFunciones, armario)

    val vista = RepositorioVista(supabase, clienteFunciones)

    private val googleCalendar = ServicioGoogleCalendar()
    val calendario = RepositorioCalendario(supabase, armario, clienteFunciones, googleCalendar)

    val asistente = RepositorioAsistente(supabase, clienteFunciones, armario)

    val ajustes = RepositorioAjustes(supabase, clienteFunciones, armario)

    val preferencias = Preferencias(contexto.applicationContext)

    val sesion: Sesion = SesionSupabase(supabase, alSalir = { armario.limpiar(); asistente.limpiar() })
}
