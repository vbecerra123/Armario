package com.vbecerra.armarioia.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.Sesion
import com.vbecerra.armarioia.datos.traducir
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ModoLogin { ENTRAR, REGISTRO, RECUPERAR }

data class Aviso(val texto: String, val esError: Boolean)

data class EstadoLogin(
    val modo: ModoLogin = ModoLogin.ENTRAR,
    val apodo: String = "",
    val correo: String = "",
    val contrasena: String = "",
    val aviso: Aviso? = null,
    val enviando: Boolean = false,
) {
    /** Texto del botón principal, como en docs/app.js. */
    val textoBoton: String
        get() = when (modo) {
            ModoLogin.ENTRAR -> "Entrar"
            ModoLogin.REGISTRO -> "Crear cuenta"
            ModoLogin.RECUPERAR -> "Enviar enlace"
        }
}

/** Validación de la web: correo válido y contraseña de al menos 8 caracteres (salvo al recuperar). */
object ValidacionLogin {
    private val formatoCorreo = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

    fun error(modo: ModoLogin, correo: String, contrasena: String): String? = when {
        !formatoCorreo.matches(correo.trim()) -> "Escribe un correo válido."
        modo != ModoLogin.RECUPERAR && contrasena.length < 8 -> "La contraseña debe tener al menos 8 caracteres."
        else -> null
    }
}

class LoginViewModel(private val sesion: Sesion) : ViewModel() {

    private val _estado = MutableStateFlow(EstadoLogin())
    val estado: StateFlow<EstadoLogin> = _estado.asStateFlow()

    fun cambiarModo(modo: ModoLogin) = _estado.update { it.copy(modo = modo, aviso = null) }
    fun cambiarApodo(valor: String) = _estado.update { it.copy(apodo = valor, aviso = null) }
    fun cambiarCorreo(valor: String) = _estado.update { it.copy(correo = valor, aviso = null) }
    fun cambiarContrasena(valor: String) = _estado.update { it.copy(contrasena = valor, aviso = null) }

    fun enviar() {
        val e = _estado.value
        if (e.enviando) return
        ValidacionLogin.error(e.modo, e.correo, e.contrasena)?.let { mensaje ->
            _estado.update { it.copy(aviso = Aviso(mensaje, esError = true)) }
            return
        }
        val correo = e.correo.trim()
        _estado.update { it.copy(enviando = true, aviso = null) }
        viewModelScope.launch {
            val aviso = try {
                when (e.modo) {
                    // Al entrar, el cambio de sesión lleva a Hoy; no hace falta aviso.
                    ModoLogin.ENTRAR -> { sesion.entrar(correo, e.contrasena); null }
                    ModoLogin.REGISTRO ->
                        if (sesion.crearCuenta(e.apodo.trim(), correo, e.contrasena)) null
                        else Aviso("Te enviamos un correo para confirmar tu cuenta. Ábrelo y vuelve aquí.", esError = false)
                    ModoLogin.RECUPERAR -> {
                        sesion.enviarRecuperacion(correo)
                        Aviso("Si el correo existe, te llegará un enlace para cambiar la contraseña.", esError = false)
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (error: Exception) {
                Aviso(traducir(error), esError = true)
            }
            _estado.update { it.copy(enviando = false, aviso = aviso) }
        }
    }

    companion object {
        val Fabrica = viewModelFactory {
            initializer { LoginViewModel((this[APPLICATION_KEY] as ArmarioApp).contenedor.sesion) }
        }
    }
}
