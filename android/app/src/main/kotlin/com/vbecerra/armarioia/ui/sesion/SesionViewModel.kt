package com.vbecerra.armarioia.ui.sesion

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.EstadoSesion
import com.vbecerra.armarioia.datos.Sesion
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Estado global de la sesión: decide si se muestra el login o la app, y sostiene la pantalla de inicio. */
class SesionViewModel(private val sesion: Sesion) : ViewModel() {

    val estado: StateFlow<EstadoSesion> = sesion.estado
        .runningFold(EstadoSesion.Cargando as EstadoSesion, ::siguienteEstado)
        .stateIn(viewModelScope, SharingStarted.Eagerly, EstadoSesion.Cargando)

    fun salir() {
        viewModelScope.launch { sesion.salir() }
    }

    companion object {
        /**
         * Al volver a la app (por ejemplo, después de tomar una foto con la cámara), supabase-kt vuelve a leer la sesión
         * guardada y por un momento dice "cargando". Si la persona ya estaba dentro, se ignora ese momento: si no,
         * la app se desmontaría y perdería la pantalla en la que estaba (volvería a Hoy).
         * Solo "fuera" (cerró sesión o la sesión ya no sirve) saca de la app.
         */
        fun siguienteEstado(anterior: EstadoSesion, nuevo: EstadoSesion): EstadoSesion =
            if (nuevo == EstadoSesion.Cargando && anterior is EstadoSesion.Dentro) anterior else nuevo

        val Fabrica = viewModelFactory {
            initializer { SesionViewModel((this[APPLICATION_KEY] as ArmarioApp).contenedor.sesion) }
        }
    }
}
