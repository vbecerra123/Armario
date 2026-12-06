package com.vbecerra.armarioia

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vbecerra.armarioia.datos.EstadoSesion
import com.vbecerra.armarioia.navegacion.RaizApp
import com.vbecerra.armarioia.ui.sesion.SesionViewModel
import com.vbecerra.armarioia.ui.theme.ArmarioIATheme

class MainActivity : ComponentActivity() {

    private val sesionVm: SesionViewModel by viewModels { SesionViewModel.Fabrica }

    override fun onCreate(savedInstanceState: Bundle?) {
        // La pantalla de inicio sigue visible hasta saber si hay sesión guardada: así no parpadea el login.
        installSplashScreen().setKeepOnScreenCondition { sesionVm.estado.value == EstadoSesion.Cargando }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val estado by sesionVm.estado.collectAsStateWithLifecycle()
            ArmarioIATheme { RaizApp(estado = estado, onSalir = sesionVm::salir) }
        }
    }
}
