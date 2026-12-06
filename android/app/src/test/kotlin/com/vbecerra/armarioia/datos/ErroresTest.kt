package com.vbecerra.armarioia.datos

import java.io.IOException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Test

class ErroresTest {

    @Test
    fun `traduce los mensajes de Supabase igual que la web`() {
        assertEquals("Correo o contraseña incorrectos.", traducir("Invalid login credentials"))
        assertEquals("Primero confirma tu correo con el enlace que te enviamos.", traducir("Email not confirmed"))
        assertEquals("Ese correo ya tiene cuenta. Usa \"Entrar\".", traducir("User already registered"))
        assertEquals("Demasiados intentos. Espera un momento y vuelve a intentar.", traducir("email rate limit exceeded"))
        assertEquals("La contraseña es muy corta.", traducir("Password should be at least 8 characters."))
    }

    @Test
    fun `sin mensaje da el texto general y uno desconocido se muestra tal cual`() {
        assertEquals(ALGO_SALIO_MAL, traducir(null as String?))
        assertEquals(ALGO_SALIO_MAL, traducir(""))
        assertEquals("Signups not allowed for this instance", traducir("Signups not allowed for this instance"))
    }

    @Test
    fun `los errores de red se muestran como sin conexion`() {
        assertEquals(SIN_CONEXION, traducir(UnknownHostException("jupwjapcmewyguoghkqx.supabase.co")))
        assertEquals(SIN_CONEXION, traducir(IOException("timeout")))
        assertEquals(SIN_CONEXION, traducir(RuntimeException("envoltorio", UnknownHostException())))
    }
}
