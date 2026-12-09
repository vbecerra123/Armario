package com.vbecerra.armarioia

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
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
        val preferencias = (application as ArmarioApp).contenedor.preferencias
        setContent {
            val estado by sesionVm.estado.collectAsStateWithLifecycle()
            // Apariencia elegida en Ajustes: automático (el del sistema), claro u oscuro.
            val tema by preferencias.tema.collectAsState(initial = "sistema")
            val paleta by preferencias.paleta.collectAsState(initial = "lino")
            val oscuro = when (tema) {
                "claro" -> false
                "oscuro" -> true
                else -> isSystemInDarkTheme()
            }
            ArmarioIATheme(darkTheme = oscuro, paleta = paleta) { RaizApp(estado = estado) }
        }
    }
}
