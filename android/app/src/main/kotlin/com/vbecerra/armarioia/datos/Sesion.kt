package com.vbecerra.armarioia.datos

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

sealed interface EstadoSesion {
    /** Leyendo la sesión guardada en el teléfono: se muestra la pantalla de inicio. */
    data object Cargando : EstadoSesion
    data object Fuera : EstadoSesion
    data class Dentro(val correo: String?) : EstadoSesion
}

/** Lo que la app necesita del login. Es una interfaz para poder probar los ViewModels sin red. */
interface Sesion {
    val estado: Flow<EstadoSesion>
    suspend fun entrar(correo: String, contrasena: String)
    /** Devuelve true si la cuenta quedó con sesión iniciada; false si primero hay que confirmar el correo. */
    suspend fun crearCuenta(apodo: String, correo: String, contrasena: String): Boolean
    suspend fun enviarRecuperacion(correo: String)
    suspend fun salir()
}

class SesionSupabase(
    private val supabase: SupabaseClient,
    /** Borra lo que la app guardó en memoria de esta cuenta. */
    private val alSalir: () -> Unit = {},
) : Sesion {

    override val estado: Flow<EstadoSesion> = supabase.auth.sessionStatus.map { estado ->
        when (estado) {
            is SessionStatus.Initializing -> EstadoSesion.Cargando
            is SessionStatus.NotAuthenticated -> EstadoSesion.Fuera
            is SessionStatus.Authenticated -> EstadoSesion.Dentro(estado.session.user?.email)
            // Sin conexión no se pudo renovar el token, pero la sesión sigue guardada: la persona sigue dentro
            // y supabase-kt reintenta la renovación solo.
            is SessionStatus.RefreshFailure -> EstadoSesion.Dentro(supabase.auth.currentUserOrNull()?.email)
        }
    }

    override suspend fun entrar(correo: String, contrasena: String) {
        supabase.auth.signInWith(Email) {
            email = correo
            password = contrasena
        }
    }

    override suspend fun crearCuenta(apodo: String, correo: String, contrasena: String): Boolean {
        // Igual que la web (docs/app.js): el apodo va en los metadatos y el trigger lo copia a `perfiles`.
        val usuarioSinSesion = supabase.auth.signUpWith(Email, redirectUrl = URL_WEB) {
            email = correo
            password = contrasena
            data = buildJsonObject { put("apodo", apodo) }
        }
        // Con "confirmar correo" activo, supabase-kt devuelve el usuario y NO inicia sesión.
        return usuarioSinSesion == null
    }

    override suspend fun enviarRecuperacion(correo: String) {
        supabase.auth.resetPasswordForEmail(email = correo, redirectUrl = URL_WEB)
    }

    override suspend fun salir() {
        try {
            supabase.auth.signOut()
        } catch (e: Exception) {
            // Sin conexión no se puede avisar al servidor, pero la sesión se borra del teléfono igual.
            supabase.auth.clearSession()
        } finally {
            alSalir()
        }
    }
}
