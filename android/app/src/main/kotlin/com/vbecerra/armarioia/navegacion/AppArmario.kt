package com.vbecerra.armarioia.navegacion

import android.content.res.Configuration
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.vbecerra.armarioia.R
import com.vbecerra.armarioia.datos.EstadoSesion
import com.vbecerra.armarioia.ui.armario.PantallaArmario
import com.vbecerra.armarioia.ui.armario.PantallaPrenda
import com.vbecerra.armarioia.ui.hoy.PantallaHoy
import com.vbecerra.armarioia.ui.componentes.LogoMarca
import com.vbecerra.armarioia.ui.login.PantallaLogin
import com.vbecerra.armarioia.ui.pantallas.PantallaAjustesTemporal
import com.vbecerra.armarioia.ui.pantallas.PantallaPendiente
import com.vbecerra.armarioia.ui.theme.ArmarioIATheme

/**
 * Raíz de la app según la sesión: login si no hay sesión, la app si la hay.
 * Mientras carga, no se dibuja nada: la pantalla de inicio del sistema sigue visible (ver MainActivity).
 */
@Composable
fun RaizApp(estado: EstadoSesion, onSalir: () -> Unit) {
    when (estado) {
        EstadoSesion.Cargando -> Unit
        EstadoSesion.Fuera -> PantallaLogin()
        // La pila de navegación vive dentro de esta rama: al salir y volver a entrar se empieza en Hoy.
        is EstadoSesion.Dentro -> AppArmario(correo = estado.correo, onSalir = onSalir)
    }
}

/** La app con sesión: cabecera, contenido según la pila de navegación y barra de pestañas. */
@Composable
fun AppArmario(correo: String? = null, onSalir: () -> Unit = {}) {
    val pila = rememberNavBackStack(Hoy)
    val irA: (Seccion) -> Unit = { seccion ->
        val nueva = Navegacion.pilaPara(seccion)
        if (pila.toList() != nueva) {
            pila.addAll(nueva)                      // primero se agrega, para que la pila nunca quede vacía
            repeat(pila.size - nueva.size) { pila.removeAt(0) }
        }
    }

    MarcoApp(
        seccionActual = Navegacion.seccionActual(pila),
        onSeccion = irA,
        onAsistente = { if (pila.lastOrNull() != Asistente) pila.add(Asistente) },
        // El formulario de prenda ocupa toda la pantalla (tiene su propia barra con "atrás").
        mostrarBarras = pila.lastOrNull() !is EditarPrenda,
    ) { modifier ->
        NavDisplay(
            backStack = pila,
            onBack = { pila.removeLastOrNull() },
            modifier = modifier,
            // Cada pantalla guarda su estado y tiene sus propios ViewModels, que se borran al salir de ella.
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            entryProvider = entryProvider {
                entry<Hoy> {
                    PantallaHoy(
                        // El asistente recibe la pregunta en la Fase 8; por ahora solo se abre.
                        onAsistente = { _ -> if (pila.lastOrNull() != Asistente) pila.add(Asistente) },
                        onCalendario = { irA(Seccion.CALENDARIO) },
                    )
                }
                entry<Calendario> { PantallaPendiente("Calendario", fase = 7) }
                entry<Armar> { PantallaPendiente("Armar mi pinta", fase = 6) }
                entry<MiArmario> {
                    PantallaArmario(
                        onAgregar = { pila.add(EditarPrenda()) },
                        onEditar = { p -> pila.add(EditarPrenda(p.id)) },
                    )
                }
                entry<EditarPrenda> { destino ->
                    PantallaPrenda(prendaId = destino.prendaId, onCerrar = { if (pila.lastOrNull() is EditarPrenda) pila.removeLastOrNull() })
                }
                entry<Ajustes> { PantallaAjustesTemporal(correo = correo, onSalir = onSalir) }
                entry<Asistente> { PantallaPendiente("Asistente", fase = 8) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarcoApp(
    seccionActual: Seccion,
    onSeccion: (Seccion) -> Unit,
    onAsistente: () -> Unit,
    mostrarBarras: Boolean = true,
    contenido: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // Sin barras, la pantalla de adentro (con su propio Scaffold) maneja los bordes del sistema.
        contentWindowInsets = if (mostrarBarras) ScaffoldDefaults.contentWindowInsets else WindowInsets(0),
        topBar = {
            if (mostrarBarras) TopAppBar(
                title = { LogoMarca() },
                actions = {
                    IconButton(onClick = onAsistente) {
                        Icon(painterResource(R.drawable.ic_asistente), contentDescription = "Asistente")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (mostrarBarras) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Seccion.entries.forEach { seccion ->
                    NavigationBarItem(
                        selected = seccion == seccionActual,
                        onClick = { onSeccion(seccion) },
                        icon = { Icon(painterResource(seccion.icono), contentDescription = null) },
                        label = { Text(seccion.nombre, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                            indicatorColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
        },
    ) { relleno ->
        contenido(Modifier.fillMaxSize().padding(relleno))
    }
}

@Preview(name = "Claro", showSystemUi = true)
@Preview(name = "Oscuro", showSystemUi = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MarcoAppPreview() {
    ArmarioIATheme {
        MarcoApp(seccionActual = Seccion.ARMARIO, onSeccion = {}, onAsistente = {}) { modifier ->
            PantallaPendiente("Mi armario", fase = 3, modifier = modifier)
        }
    }
}
