package com.vbecerra.armarioia.datos

import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import java.io.IOException

const val SIN_CONEXION = "Sin conexión. Revisa tu internet e intenta de nuevo."
const val ALGO_SALIO_MAL = "Algo salió mal. Intenta de nuevo."

/**
 * Mensajes en español. Los textos y las reglas salen de `traducir()` en Armario/docs/app.js,
 * más el caso "sin conexión", que en la web lo muestra el navegador.
 */
fun traducir(mensaje: String?): String {
    val m = mensaje.orEmpty()
    fun tiene(patron: String) = Regex(patron, RegexOption.IGNORE_CASE).containsMatchIn(m)
    return when {
        tiene("invalid login credentials") -> "Correo o contraseña incorrectos."
        tiene("email not confirmed") -> "Primero confirma tu correo con el enlace que te enviamos."
        tiene("already registered") -> "Ese correo ya tiene cuenta. Usa \"Entrar\"."
        tiene("rate limit") -> "Demasiados intentos. Espera un momento y vuelve a intentar."
        tiene("password") && tiene("least") -> "La contraseña es muy corta."
        // Storage: el bucket `prendas` acepta fotos de máx. 5 MB
        tiene("exceeded the maximum allowed size|payload too large|entity too large") -> "La foto pesa más de 5 MB. Elige otra."
        tiene("jwt expired|invalid jwt") -> "Tu sesión venció. Vuelve a entrar."
        m.isBlank() -> ALGO_SALIO_MAL
        else -> m
    }
}

/** Traduce cualquier error de red o de Supabase a un mensaje para la persona. */
fun traducir(error: Throwable): String = when (error) {
    is HttpRequestException, is HttpRequestTimeoutException, is IOException -> SIN_CONEXION
    // supabase-kt arma `message` con varias líneas (URL, encabezados); el texto útil está en `error`/`description`.
    is RestException -> traducir(listOfNotNull(error.error, error.description).joinToString(" "))
    else -> if (error.cause != null && error.cause !== error) traducir(error.cause!!) else traducir(error.message)
}
