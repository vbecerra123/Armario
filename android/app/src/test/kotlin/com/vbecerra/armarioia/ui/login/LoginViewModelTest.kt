package com.vbecerra.armarioia.ui.login

import com.vbecerra.armarioia.datos.EstadoSesion
import com.vbecerra.armarioia.datos.Sesion
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class SesionFalsa : Sesion {
    override val estado: Flow<EstadoSesion> = MutableStateFlow(EstadoSesion.Fuera)
    var errorAlEntrar: Exception? = null
    var registroIniciaSesion = false
    val llamadas = mutableListOf<String>()

    override suspend fun entrar(correo: String, contrasena: String) {
        llamadas += "entrar:$correo"
        errorAlEntrar?.let { throw it }
    }
    override suspend fun crearCuenta(apodo: String, correo: String, contrasena: String): Boolean {
        llamadas += "registro:$apodo:$correo"
        return registroIniciaSesion
    }
    override suspend fun enviarRecuperacion(correo: String) { llamadas += "recuperar:$correo" }
    override suspend fun salir() { llamadas += "salir" }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {

    private val sesion = SesionFalsa()
    private lateinit var vm: LoginViewModel

    @Before fun antes() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        vm = LoginViewModel(sesion)
    }

    @After fun despues() = Dispatchers.resetMain()

    @Test
    fun `valida correo y contrasena antes de llamar a Supabase`() = runTest {
        vm.cambiarCorreo("no-es-correo")
        vm.cambiarContrasena("12345678")
        vm.enviar()
        assertEquals("Escribe un correo válido.", vm.estado.value.aviso?.texto)

        vm.cambiarCorreo("ana@correo.com")
        vm.cambiarContrasena("corta")
        vm.enviar()
        assertEquals("La contraseña debe tener al menos 8 caracteres.", vm.estado.value.aviso?.texto)
        assertTrue(sesion.llamadas.isEmpty())
    }

    @Test
    fun `entrar con datos validos llama a la sesion sin espacios en el correo`() = runTest {
        vm.cambiarCorreo("  ana@correo.com ")
        vm.cambiarContrasena("secreta123")
        vm.enviar()
        assertEquals(listOf("entrar:ana@correo.com"), sesion.llamadas)
        assertNull(vm.estado.value.aviso)
        assertFalse(vm.estado.value.enviando)
    }

    @Test
    fun `contrasena mala o sin red muestran el mensaje en espanol`() = runTest {
        vm.cambiarCorreo("ana@correo.com")
        vm.cambiarContrasena("secreta123")

        sesion.errorAlEntrar = RuntimeException("Invalid login credentials")
        vm.enviar()
        assertEquals("Correo o contraseña incorrectos.", vm.estado.value.aviso?.texto)
        assertTrue(vm.estado.value.aviso!!.esError)

        sesion.errorAlEntrar = UnknownHostException()
        vm.enviar()
        assertEquals("Sin conexión. Revisa tu internet e intenta de nuevo.", vm.estado.value.aviso?.texto)
    }

    @Test
    fun `crear cuenta que pide confirmar correo avisa que revise el correo`() = runTest {
        vm.cambiarModo(ModoLogin.REGISTRO)
        vm.cambiarApodo(" Ana ")
        vm.cambiarCorreo("ana@correo.com")
        vm.cambiarContrasena("secreta123")
        vm.enviar()
        assertEquals(listOf("registro:Ana:ana@correo.com"), sesion.llamadas)
        assertEquals("Te enviamos un correo para confirmar tu cuenta. Ábrelo y vuelve aquí.", vm.estado.value.aviso?.texto)
        assertFalse(vm.estado.value.aviso!!.esError)
    }

    @Test
    fun `recuperar no pide contrasena y confirma el envio`() = runTest {
        vm.cambiarModo(ModoLogin.RECUPERAR)
        assertEquals("Enviar enlace", vm.estado.value.textoBoton)
        vm.cambiarCorreo("ana@correo.com")
        vm.enviar()
        assertEquals(listOf("recuperar:ana@correo.com"), sesion.llamadas)
        assertEquals("Si el correo existe, te llegará un enlace para cambiar la contraseña.", vm.estado.value.aviso?.texto)
    }
}
