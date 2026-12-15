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
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.navigation3.runtime.NavKey
import com.vbecerra.armarioia.R
import com.vbecerra.armarioia.datos.EstadoSesion
import com.vbecerra.armarioia.datos.ParaDia
import com.vbecerra.armarioia.datos.ReglasCalendario
import com.vbecerra.armarioia.datos.hoyBogota
import com.vbecerra.armarioia.ui.ajustes.PantallaAjustes
import com.vbecerra.armarioia.ui.ajustes.PantallaHistorial
import com.vbecerra.armarioia.ui.armar.PantallaArmar
import com.vbecerra.armarioia.ui.armario.PantallaArmario
import com.vbecerra.armarioia.ui.armario.PantallaPrenda
import com.vbecerra.armarioia.ui.asistente.PantallaAsistente
import com.vbecerra.armarioia.ui.calendario.PantallaCalendario
import com.vbecerra.armarioia.ui.hoy.PantallaHoy
import com.vbecerra.armarioia.ui.componentes.LogoMarca
import com.vbecerra.armarioia.ui.login.PantallaLogin
import com.vbecerra.armarioia.ui.mas.PantallaMas
import com.vbecerra.armarioia.ui.pantallas.PantallaPendiente
import com.vbecerra.armarioia.ui.compras.PantallaDeseos
import com.vbecerra.armarioia.ui.compras.PantallaMeLoCompro
import com.vbecerra.armarioia.ui.estadisticas.PantallaEstadisticas
import com.vbecerra.armarioia.ui.retos.PantallaRetos
import com.vbecerra.armarioia.ui.soltar.PantallaSoltar
import com.vbecerra.armarioia.ui.theme.ArmarioIATheme
import com.vbecerra.armarioia.ui.viajes.PantallaViaje
import com.vbecerra.armarioia.ui.viajes.PantallaViajes

/**
 * Raíz de la app según la sesión: login si no hay sesión, la app si la hay.
 * Mientras carga, no se dibuja nada: la pantalla de inicio del sistema sigue visible (ver MainActivity).
 */
@Composable
fun RaizApp(estado: EstadoSesion) {
    when (estado) {
        EstadoSesion.Cargando -> Unit
        EstadoSesion.Fuera -> PantallaLogin()
        // La pila de navegación vive dentro de esta rama: al salir y volver a entrar se empieza en Hoy.
        is EstadoSesion.Dentro -> AppArmario()
    }
}

/** La app con sesión: cabecera, contenido según la pila de navegación y barra de pestañas. */
@Composable
fun AppArmario() {
    val pila = rememberNavBackStack(Hoy)
    /** Ir a una pestaña (opcionalmente con datos: un día, una fecha para armar). */
    val irA: (Seccion, NavKey) -> Unit = { seccion, destino ->
        val nueva = Navegacion.pilaPara(seccion, destino)
        if (pila.toList() != nueva) {
            pila.addAll(nueva)                      // primero se agrega, para que la pila nunca quede vacía
            repeat(pila.size - nueva.size) { pila.removeAt(0) }
        }
    }
    val abrirAsistente: (String?) -> Unit = { pregunta ->
        if (pila.lastOrNull() is Asistente) pila.removeLastOrNull()
        pila.add(Asistente(pregunta))
    }

    MarcoApp(
        seccionActual = Navegacion.seccionActual(pila),
        onSeccion = { irA(it, it.destino) },
        onAsistente = { if (pila.lastOrNull() !is Asistente) pila.add(Asistente()) },
        onMas = { if (pila.lastOrNull() !is Mas) pila.add(Mas) },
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
                        onAsistente = abrirAsistente,
                        // Con el día: el calendario baja hasta "Lo que te pusiste hoy" / la pinta planeada.
                        onCalendario = { irA(Seccion.CALENDARIO, Calendario(hoyBogota())) },
                        onRetos = { pila.add(Retos) },
                    )
                }
                entry<Calendario> { d ->
                    PantallaCalendario(
                        dia = d.dia,
                        onArmarPara = { fecha -> irA(Seccion.ARMAR, Armar(fecha = fecha)) },
                        onArmarEvento = { evento ->
                            irA(
                                Seccion.ARMAR,
                                Armar(
                                    fecha = evento.fecha,
                                    momento = evento.etiqueta,
                                    evento = evento.id,
                                    plan = ReglasCalendario.planDeEvento(evento.titulo),
                                ),
                            )
                        },
                        onElegirDeMisPintas = { fecha -> irA(Seccion.ARMAR, Armar(elegirPara = fecha, pestana = 1)) },
                    )
                }
                entry<Armar> { a ->
                    PantallaArmar(
                        para = ParaDia(a.fecha, a.momento, a.evento, a.plan),
                        elegirPara = a.elegirPara,
                        pestanaInicial = a.pestana,
                        onVerCalendario = { fecha -> irA(Seccion.CALENDARIO, Calendario(fecha)) },
                        onAgregarPrendas = { irA(Seccion.ARMARIO, MiArmario) },
                    )
                }
                entry<MiArmario> {
                    PantallaArmario(
                        onAgregar = { pila.add(EditarPrenda()) },
                        onEditar = { p -> pila.add(EditarPrenda(p.id)) },
                    )
                }
                entry<EditarPrenda> { destino ->
                    PantallaPrenda(prendaId = destino.prendaId, onCerrar = { if (pila.lastOrNull() is EditarPrenda) pila.removeLastOrNull() })
                }
                entry<Ajustes> {
                    PantallaAjustes(onAsistente = { abrirAsistente(null) })
                }
                entry<Mas> {
                    PantallaMas(
                        onEstadisticas = { pila.add(Estadisticas) },
                        onMeLoCompro = { pila.add(MeLoCompro) },
                        onDeseos = { pila.add(Deseos) },
                        onSoltar = { pila.add(Soltar) },
                        onHistorial = { pila.add(Historial) },
                        onViajes = { pila.add(Viajes) },
                        onRetos = { pila.add(Retos) },
                    )
                }
                entry<Historial> { PantallaHistorial() }
                entry<Asistente> { a -> PantallaAsistente(pregunta = a.pregunta) }
                entry<Estadisticas> {
                    PantallaEstadisticas(
                        onDeseos = { pila.add(Deseos) },
                        onSoltar = { pila.add(Soltar) },
                    )
                }
                entry<MeLoCompro> {
                    PantallaMeLoCompro(
                        onAgregarPrenda = { pila.add(EditarPrenda()) },
                        onDeseos = { pila.add(Deseos) },
                    )
                }
                entry<Deseos> {
                    PantallaDeseos(
                        onYaLaCompre = { pila.add(EditarPrenda()) },
                        onMeLoCompro = { pila.add(MeLoCompro) },
                    )
                }
                entry<Viajes> {
                    PantallaViajes(onAbrir = { id -> pila.add(ViajeDetalle(id)) })
                }
                entry<ViajeDetalle> { v ->
                    PantallaViaje(id = v.viajeId, onCerrar = { if (pila.lastOrNull() is ViajeDetalle) pila.removeLastOrNull() })
                }
                entry<Retos> { PantallaRetos() }
                entry<Soltar> { PantallaSoltar() }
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
    onMas: () -> Unit = {},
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
                    IconButton(onClick = onMas) {
                        Icon(painterResource(R.drawable.ic_mas), contentDescription = "Más")
                    }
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
                        // Con letra grande o pantallas angostas, "Calendario" se encoge en vez de cortarse.
                        label = {
                            Text(
                                seccion.nombre, maxLines = 1, softWrap = false,
                                autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize),
                            )
                        },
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
