package com.vbecerra.armarioia.ui.calendario

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import coil3.compose.AsyncImage
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.vbecerra.armarioia.datos.EventoGoogle
import com.vbecerra.armarioia.datos.Clima
import com.vbecerra.armarioia.datos.ALCANCES_GOOGLE_CALENDAR
import com.vbecerra.armarioia.datos.OutfitCal
import com.vbecerra.armarioia.datos.ReglasCalendario
import com.vbecerra.armarioia.ui.armar.FotosPinta
import com.vbecerra.armarioia.ui.componentes.BotonDegradado
import com.vbecerra.armarioia.ui.componentes.Tarjeta
import com.vbecerra.armarioia.ui.vista.PiezaVista
import com.vbecerra.armarioia.ui.vista.VistaPinta
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val OLIVA_USADO = Color(0xFF718064)

/** Posición del detalle del día en la lista: título, Google Calendar, pronóstico de la semana, mes, día. */
private const val INDICE_DIA = 4

@Composable
fun PantallaCalendario(
    dia: String?,
    onArmarPara: (fecha: String) -> Unit,
    onArmarEvento: (EventoGoogle) -> Unit,
    onElegirDeMisPintas: (fecha: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm: CalendarioViewModel = viewModel(key = "calendario-$dia", factory = CalendarioViewModel.fabrica(dia))
    val e by vm.estado.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val googleClient = remember(context) { Identity.getAuthorizationClient(context) }
    val googleScopes = remember { ALCANCES_GOOGLE_CALENDAR.map(::Scope) }
    val authLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { resultado ->
        val intent = resultado.data
        if (intent == null) {
            val detalle = if (resultado.resultCode == Activity.RESULT_CANCELED) {
                "Google cerró la autorización sin devolver el resultado. Revisa la configuración OAuth de Android."
            } else {
                "Google no devolvió el resultado de autorización (código ${resultado.resultCode})."
            }
            vm.mostrarErrorGoogle(detalle)
        } else {
            try {
                val token = googleClient.getAuthorizationResultFromIntent(intent).accessToken
                if (token.isNullOrBlank()) vm.mostrarErrorGoogle("Google no entregó un token de acceso.")
                else vm.conectarGoogle(token)
            } catch (err: ApiException) {
                val mensajeGoogle = err.status.statusMessage.orEmpty()
                val detalle = when (err.statusCode) {
                    CommonStatusCodes.CANCELED, 12501 -> "Autorización cancelada. Si no la cancelaste, revisa el OAuth Android (paquete y SHA-1)."
                    CommonStatusCodes.DEVELOPER_ERROR -> "Google rechazó la configuración OAuth (DEVELOPER_ERROR). Verifica el paquete y el SHA-1 de esta compilación en Google Cloud."
                    else -> if ("UNREGISTERED_ON_API_CONSOLE" in mensajeGoogle) {
                        // Google no encuentra un cliente OAuth de Android con el paquete y la firma (SHA-1) de esta APK.
                        "Google no reconoce esta instalación de la app. Falta registrar en Google Cloud un cliente OAuth " +
                            "de Android con el paquete com.vbecerra.armarioia y el SHA-1 de la firma de esta APK."
                    } else {
                        "Google rechazó la autorización (código ${err.statusCode}): ${mensajeGoogle.ifBlank { "sin más detalles" }}."
                    }
                }
                vm.mostrarErrorGoogle(detalle)
            } catch (err: Exception) {
                vm.mostrarErrorGoogle(err.message ?: "No se pudo completar la autorización de Google.")
            }
        }
    }

    fun autorizarGoogle(silenciosa: Boolean) {
        if (!vm.iniciarAutorizacionGoogle()) return
        val solicitud = AuthorizationRequest.builder().setRequestedScopes(googleScopes).build()
        googleClient.authorize(solicitud)
            .addOnSuccessListener { resultado ->
                if (resultado.hasResolution()) {
                    if (silenciosa) {
                        vm.desconectarGoogle()
                    } else {
                        val pendingIntent = resultado.pendingIntent
                        if (pendingIntent == null) {
                            vm.mostrarErrorGoogle("Google requiere autorización, pero no entregó una pantalla para continuar.")
                        } else {
                            authLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
                        }
                    }
                } else {
                    val token = resultado.accessToken
                    if (token.isNullOrBlank()) {
                        if (silenciosa) vm.desconectarGoogle()
                        else vm.mostrarErrorGoogle("Google no entregó un token de acceso.")
                    }
                    else vm.conectarGoogle(token)
                }
            }
            .addOnFailureListener { err ->
                // La comprobación al volver a la pantalla no debe llenar la tarjeta de errores que la persona no pidió.
                if (silenciosa) vm.desconectarGoogle()
                else vm.mostrarErrorGoogle(mensajeErrorGoogle(err))
            }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, googleClient) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.alVolver { autorizarGoogle(silenciosa = true) }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // El detalle del día ("Lo que te pusiste hoy", las pintas planeadas) va al final, debajo del mes: al tocar
    // un día, o al abrir la pantalla para un día concreto (desde Hoy o Armar), se baja hasta él, como el
    // scrollIntoView de docs/calendario.js. Antes había que encontrarlo a mano.
    val lista = rememberLazyListState()
    val alcance = rememberCoroutineScope()
    var bajarAlAbrir by rememberSaveable { mutableStateOf(dia != null) }
    LaunchedEffect(e.cargando) {
        if (bajarAlAbrir && !e.cargando) {
            bajarAlAbrir = false
            lista.animateScrollToItem(INDICE_DIA)
        }
    }

    LazyColumn(
        modifier.fillMaxSize(),
        state = lista,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text("Calendario", style = MaterialTheme.typography.headlineMedium)
                Text("Tus planes y la pinta que tienes lista para cada día.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Tarjeta {
                Text("Google Calendar", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (e.googleConectado) "Conectado. La conexión se recupera automáticamente al volver a Calendario."
                    else "Conecta tu cuenta para ver los eventos de los calendarios seleccionados.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!e.googleConectado && !e.verificandoGoogle) {
                    Button(onClick = { autorizarGoogle(silenciosa = false) }) {
                        Text("Conectar Google")
                    }
                }
                if (e.verificandoGoogle) Text("Comprobando conexión…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (e.cargandoGoogle) Text("Actualizando eventos…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                e.errorGoogle?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
        item { PronosticoSemana(e, vm) }
        item {
            Mes(e, vm) { f ->
                vm.elegir(f)
                alcance.launch { lista.animateScrollToItem(INDICE_DIA) }
            }
        }
        item { Dia(e, vm, onArmarPara, onArmarEvento, onElegirDeMisPintas) } // INDICE_DIA
    }

    e.quitando?.let {
        AlertDialog(
            onDismissRequest = { vm.pedirQuitar(null) },
            title = { Text("¿Quitar esta pinta de este día?") },
            text = { Text("La pinta sigue en Mis pintas.") },
            confirmButton = { TextButton(vm::quitar) { Text("Quitar", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ vm.pedirQuitar(null) }) { Text("Cancelar") } },
        )
    }
}

/** Mensaje en español para un fallo de la API de autorización de Google. */
private fun mensajeErrorGoogle(err: Exception): String {
    val texto = (err as? ApiException)?.status?.statusMessage ?: err.message.orEmpty()
    return when {
        "UNREGISTERED_ON_API_CONSOLE" in texto ->
            "Google no reconoce esta instalación de la app. Falta registrar en Google Cloud un cliente OAuth " +
                "de Android con el paquete com.vbecerra.armarioia y el SHA-1 de la firma de esta APK."
        (err as? ApiException)?.statusCode == CommonStatusCodes.NETWORK_ERROR -> "Sin conexión. Revisa tu internet e intenta de nuevo."
        else -> "No se pudo autorizar Google Calendar. ${texto.ifBlank { "Intenta de nuevo." }}"
    }
}

@Composable
private fun PronosticoSemana(e: EstadoCalendario, vm: CalendarioViewModel) {
    val hoyPronostico = e.pronosticos.firstOrNull()?.fecha ?: e.hoy
    val listaPronostico = rememberLazyListState()
    val indiceElegido = e.pronosticos.indexOfFirst { it.fecha == e.elegido }
    LaunchedEffect(indiceElegido) {
        if (indiceElegido >= 0) listaPronostico.animateScrollToItem(indiceElegido)
    }

    Tarjeta {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Próximos 7 días", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = vm::actualizarPronostico, enabled = !e.cargandoPronostico) {
                Text(if (e.cargandoPronostico) "Actualizando…" else "Actualizar")
            }
        }
        when {
            e.cargandoPronostico && e.pronosticos.isEmpty() ->
                Text("Consultando el pronóstico…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            e.errorPronostico != null ->
                Text(e.errorPronostico, color = MaterialTheme.colorScheme.error)
            e.pronosticos.isEmpty() ->
                Text("No hay pronóstico disponible.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> {
                Text(e.pronosticos.first().ciudad, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Text(
                    "Desliza para ver más días  →",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
                LazyRow(
                    state = listaPronostico,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(e.pronosticos, key = { it.fecha }) { clima ->
                        val seleccionado = clima.fecha == e.elegido
                        Column(
                            Modifier
                                .width(92.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(
                                    if (seleccionado) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                )
                                .border(
                                    1.dp,
                                    if (seleccionado) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    MaterialTheme.shapes.small,
                                )
                                .clickable { vm.elegir(clima.fecha) }
                                .semantics {
                                    contentDescription =
                                        "${ReglasCalendario.etiquetaPronostico(clima.fecha, hoyPronostico)}, " +
                                            "${clima.tempMin.roundToInt()} a ${clima.tempMax.roundToInt()} grados, " +
                                            "${clima.lluviaProb.roundToInt()} por ciento de lluvia"
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                ReglasCalendario.etiquetaPronostico(clima.fecha, hoyPronostico),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "${clima.tempMin.roundToInt()}°–${clima.tempMax.roundToInt()}°",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text("${clima.lluviaProb.roundToInt()}% lluvia", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Text(
                    "Pronóstico aproximado; la lluvia indica la probabilidad máxima del día.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/** Vista de mes: L a D, cada día con su miniatura y puntos (pinta planeada, pinta usada). */
@Composable
private fun Mes(e: EstadoCalendario, vm: CalendarioViewModel, onElegir: (String) -> Unit) {
    Tarjeta {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton({ vm.moverMes(-1) }, shape = MaterialTheme.shapes.small, modifier = Modifier.semantics { contentDescription = "Mes anterior" }) { Text("‹") }
            Text(ReglasCalendario.tituloMes(e.mes), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            OutlinedButton({ vm.moverMes(1) }, shape = MaterialTheme.shapes.small, modifier = Modifier.semantics { contentDescription = "Mes siguiente" }) { Text("›") }
        }
        Row {
            ReglasCalendario.DIAS_SEMANA.forEach {
                Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        e.dias.chunked(7).forEach { semana ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                semana.forEach { d -> DiaMes(d, e, Modifier.weight(1f)) { onElegir(d.toString()) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Marca(PLANEADA, MaterialTheme.colorScheme.primary); Text("pinta planeada", style = MaterialTheme.typography.bodySmall)
            Marca(USADA, OLIVA_USADO); Text("pinta usada", style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Marca(EVENTO, MaterialTheme.colorScheme.tertiary); Text("evento", style = MaterialTheme.typography.bodySmall)
        }
        e.mensaje?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun DiaMes(d: LocalDate, e: EstadoCalendario, modifier: Modifier, onClick: () -> Unit) {
    val f = d.toString()
    val pl = e.planeadasDe(f).size
    val us = e.usadasDe(f).size
    val eventos = e.eventosGoogle.count { it.fecha == f }
    val elegido = f == e.elegido
    val etiqueta = listOfNotNull(
        ReglasCalendario.tituloDia(f, e.hoy),
        if (pl > 0) "$pl pintas planeadas" else null,
        if (us > 0) "pinta usada" else null,
        if (eventos > 0) "$eventos eventos de Google Calendar" else null,
    ).joinToString(", ")
    Column(
        modifier
            .clip(MaterialTheme.shapes.extraSmall)
            .background(if (elegido) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
            .border(if (f == e.hoy) 1.5.dp else 0.dp, if (f == e.hoy) MaterialTheme.colorScheme.primary else Color.Transparent, MaterialTheme.shapes.extraSmall)
            .clickable(onClick = onClick)
            .semantics { contentDescription = etiqueta }
            .alpha(if (d.monthValue != e.mes.monthValue) 0.4f else if (f < e.hoy) 0.75f else 1f)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("${d.dayOfMonth}", style = MaterialTheme.typography.labelMedium, fontWeight = if (f == e.hoy) FontWeight.Bold else FontWeight.Normal)
        e.miniatura(f)?.let { url ->
            AsyncImage(url, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth(0.8f).aspectRatio(3f / 4f).clip(MaterialTheme.shapes.extraSmall))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.heightIn(min = 8.dp).padding(top = 2.dp)) {
            repeat(minOf(pl, 2)) { Marca(PLANEADA, MaterialTheme.colorScheme.primary) }
            if (us > 0) Marca(USADA, OLIVA_USADO)
            if (eventos > 0) Marca(EVENTO, MaterialTheme.colorScheme.tertiary)
        }
    }
}

// Cada marca tiene su propia forma, no solo su color: así se distinguen también con daltonismo.
private const val PLANEADA = "●"
private const val USADA = "✓"
private const val EVENTO = "◆"

@Composable
private fun Marca(simbolo: String, color: Color) = Text(
    simbolo,
    color = color,
    fontSize = 9.sp,
    lineHeight = 10.sp,
    fontWeight = FontWeight.Bold,
    modifier = Modifier.clearAndSetSemantics { },
)

/** El día elegido: pintas planeadas, lo que se puso, y armar o elegir una pinta si es hoy o después. */
@Composable
private fun Dia(
    e: EstadoCalendario,
    vm: CalendarioViewModel,
    onArmarPara: (String) -> Unit,
    onArmarEvento: (EventoGoogle) -> Unit,
    onElegir: (String) -> Unit,
) {
    val planDia = e.planeadasDe(e.elegido)
    val usadasDia = e.usadasDe(e.elegido)
    val eventosDia = e.eventosGoogle.filter { it.fecha == e.elegido }
    val climaDia = e.pronosticos.firstOrNull { it.fecha == e.elegido }
    Tarjeta {
        Text(ReglasCalendario.tituloDia(e.elegido, e.hoy).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleLarge)
        climaDia?.let { PronosticoDelDia(it) }
        if (eventosDia.isNotEmpty()) {
            Text("Eventos de Google Calendar", style = MaterialTheme.typography.titleMedium)
            eventosDia.forEach { evento ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        evento.etiqueta,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (e.futuro) {
                        OutlinedButton(
                            onClick = { onArmarEvento(evento) },
                            shape = MaterialTheme.shapes.small,
                        ) { Text("Armar") }
                    }
                }
            }
        }
        if (planDia.isNotEmpty()) {
            Text(if (planDia.size == 1) "Tu pinta para este día" else "Tus pintas para este día", style = MaterialTheme.typography.titleMedium)
            planDia.forEach { x ->
                val o = x.outfits ?: return@forEach
                PintaDelDia(x.momento ?: o.nombre, o, e, planeada = true,
                    onPonerHoy = { vm.ponerHoy(o.id) }, onQuitar = { vm.pedirQuitar(x) }, alGenerar = vm::vistaGenerada)
            }
        }
        if (usadasDia.isNotEmpty()) {
            Text(if (e.elegido == e.hoy) "Lo que te pusiste hoy" else "Lo que te pusiste", style = MaterialTheme.typography.titleMedium)
            usadasDia.forEach { u -> u.outfits?.let { o -> PintaDelDia(o.nombre, o, e, planeada = false) } }
        }
        if (planDia.isEmpty() && usadasDia.isEmpty()) {
            Text(if (e.futuro) "Nada planeado todavía para este día." else "No registraste ninguna pinta este día.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (e.futuro) {
            BotonDegradado("Armar una pinta para este día", { onArmarPara(e.elegido) }, Modifier.fillMaxWidth())
            OutlinedButton({ onElegir(e.elegido) }, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) { Text("Elegir de Mis pintas") }
        }
    }
}

@Composable
private fun PronosticoDelDia(clima: Clima) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Pronóstico de este día", style = MaterialTheme.typography.titleSmall)
        Text(
            "${clima.tempMin.roundToInt()}°–${clima.tempMax.roundToInt()}° · ${clima.lluviaProb.roundToInt()}% de probabilidad de lluvia",
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (clima.franjas.isNotEmpty()) {
            Text(
                clima.franjas.joinToString(" · ") {
                    "${it.franja}: ${it.tempMin.roundToInt()}°–${it.tempMax.roundToInt()}°, lluvia ${it.lluviaProb.roundToInt()}%"
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun PintaDelDia(
    titulo: String,
    o: OutfitCal,
    e: EstadoCalendario,
    planeada: Boolean,
    onPonerHoy: () -> Unit = {},
    onQuitar: () -> Unit = {},
    alGenerar: (String, String) -> Unit = { _, _ -> },
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(titulo.ifBlank { "Pinta" }, style = MaterialTheme.typography.titleSmall)
        if (planeada) {
            VistaPinta(
                piezas = o.prendas.map { PiezaVista(it.categorias?.grupo.orEmpty(), it.nombre, it.colores, it.fotoPath, it.categorias?.nombre.orEmpty()) },
                urls = e.urls, vistaUrlInicial = o.vistaPath?.let { e.urls[it] },
                asegurarOutfit = { o.id }, alGenerar = alGenerar,
            )
        } else {
            o.vistaPath?.let { e.urls[it] }?.let { url ->
                AsyncImage(url, "Cómo se veía la pinta", contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(MaterialTheme.shapes.small))
            }
        }
        FotosPinta(o.prendas, e.urls)
        if (planeada) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (e.elegido == e.hoy) {
                    val yaPuesta = e.usadas.any { it.fecha == e.hoy && it.outfits?.id == o.id }
                    BotonDegradado(if (yaPuesta) "✓ Puesta hoy" else "Me la pongo hoy", onPonerHoy, Modifier.weight(1f),
                        cargando = e.ocupado, habilitado = !yaPuesta && !e.ocupado)
                }
                TextButton(onQuitar, enabled = !e.ocupado) { Text("Quitar del día", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
