package com.vbecerra.armarioia.ui.armar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vbecerra.armarioia.datos.ParaDia
import com.vbecerra.armarioia.datos.PrendaArmar
import com.vbecerra.armarioia.ui.componentes.BotonDegradado
import com.vbecerra.armarioia.ui.componentes.Chip
import com.vbecerra.armarioia.ui.componentes.FotoPrenda
import com.vbecerra.armarioia.ui.componentes.Tarjeta
import com.vbecerra.armarioia.ui.vista.PiezaVista
import com.vbecerra.armarioia.ui.vista.VistaPinta
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Pestaña Armar: "Armar una pinta" y "Mis pintas" (como las pestañas de docs/armar.html y pintas.html).
 * [para]: si viene del calendario, para qué día se arma; [elegirPara]: si viene a elegir una pinta guardada para un día.
 */
@Composable
fun PantallaArmar(
    para: ParaDia,
    elegirPara: String?,
    pestanaInicial: Int,
    onVerCalendario: (String) -> Unit,
    onAgregarPrendas: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pestana by rememberSaveable { mutableIntStateOf(pestanaInicial) }
    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(if (pestana == 0) "Armar mi pinta" else "Mis pintas", style = MaterialTheme.typography.headlineMedium)
        }
        SecondaryTabRow(selectedTabIndex = pestana, containerColor = MaterialTheme.colorScheme.background) {
            Tab(selected = pestana == 0, onClick = { pestana = 0 }, text = { Text("Armar una pinta") })
            Tab(selected = pestana == 1, onClick = { pestana = 1 }, text = { Text("Mis pintas") })
        }
        if (pestana == 0) {
            val vm: ArmarViewModel = viewModel(key = "armar-${para.fecha}-${para.momento}", factory = ArmarViewModel.fabrica(para))
            ContenidoArmar(vm, onVerCalendario, onAgregarPrendas)
        } else {
            val vm: PintasViewModel = viewModel(key = "pintas-$elegirPara", factory = PintasViewModel.fabrica(elegirPara))
            ContenidoPintas(vm, onVerCalendario, irAArmar = { pestana = 0 })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContenidoArmar(vm: ArmarViewModel, onVerCalendario: (String) -> Unit, onAgregarPrendas: () -> Unit) {
    val e by vm.estado.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Text("Elige una prenda de cada parte y al final te digo qué tal quedó.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        ReglasArmar.textoPara(e.para, e.hoy)?.let { texto ->
            item { Text(texto, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary) }
        }
        // avance: un botón por paso, más "Tu pinta"
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(e.pasos.size + 1) { i ->
                    val esResumen = i == e.pasos.size
                    val titulo = if (esResumen) "Tu pinta" else e.pasos[i].titulo
                    val hecho = !esResumen && e.eleccion.hecho(e.pasos[i].id)
                    Chip(
                        texto = if (hecho) "✓ $titulo" else titulo,
                        marcado = i == e.paso,
                        onClick = { vm.irA(i) },
                    )
                }
            }
        }
        if (!e.enResumen && e.eleccion.prendas.isNotEmpty()) {
            item {
                Tarjeta {
                    Text("Llevas", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FilaFotos(e.eleccion.prendas, e.urls)
                }
            }
        }
        if (e.enResumen) {
            item { Resumen(e, vm, onVerCalendario) }
        } else {
            item { PasoActual(e, vm, onAgregarPrendas) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PasoActual(e: EstadoArmar, vm: ArmarViewModel, onAgregarPrendas: () -> Unit) {
    val paso = e.pasoActual ?: return
    Tarjeta {
        Text(paso.pregunta, style = MaterialTheme.typography.titleLarge)
        if (paso.id == "superior" && e.hayAlterno) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Arriba + abajo", !e.verAlterno, { vm.verAlterno(false) })
                Chip("Vestido o enterizo", e.verAlterno, { vm.verAlterno(true) })
            }
        }
        when {
            e.cargandoOpciones -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            e.error != null -> Text(e.error, color = MaterialTheme.colorScheme.error)
            e.opciones.isEmpty() -> {
                Text("No tienes prendas disponibles de este tipo.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onAgregarPrendas) { Text("Agrégalas en tu armario") }
            }
            else -> {
                // grilla de 3 columnas (dentro de LazyColumn: filas manuales)
                e.opciones.chunked(3).forEach { fila ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        fila.forEach { p ->
                            val marcada = when (paso.id) {
                                "accesorio" -> e.eleccion.accesorios.any { it.id == p.id }
                                "superior" -> e.eleccion.superior?.id == p.id
                                "inferior" -> e.eleccion.inferior?.id == p.id
                                "abrigo" -> e.eleccion.abrigo?.id == p.id
                                else -> e.eleccion.calzado?.id == p.id
                            }
                            OpcionPrenda(p, e.urls, marcada, Modifier.weight(1f)) { vm.elegir(p) }
                        }
                        repeat(3 - fila.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (e.paso > 0) OutlinedButton({ vm.irA(e.paso - 1) }, shape = MaterialTheme.shapes.small) { Text("← Atrás") }
            paso.opcional?.let { OutlinedButton(vm::omitir, shape = MaterialTheme.shapes.small) { Text(it) } }
        }
        if (e.eleccion.hecho(paso.id)) {
            BotonDegradado(
                if (e.paso == e.pasos.size - 1) "Ver mi pinta" else "Siguiente →",
                vm::siguiente, Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Foto, nombre y marca de combinación para cada prenda. */
@Composable
private fun OpcionPrenda(p: PrendaArmar, urls: Map<String, String>, marcada: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(MaterialTheme.shapes.small)
            .border(
                if (marcada) 2.5.dp else 1.dp,
                if (marcada) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                MaterialTheme.shapes.small,
            )
            .clickable(role = Role.Button, onClickLabel = "Elegir ${p.nombre}", onClick = onClick)
            .semantics { selected = marcada }
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(MaterialTheme.shapes.extraSmall)) {
            FotoPrenda(p.fotoPath, p.fotoPath?.let { urls[it] }, p.nombre, p.colores.firstOrNull(), p.categoria, Modifier.fillMaxSize())
            if (p.combina) {
                Text(
                    "Combina", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.TopStart).padding(4.dp)
                        .background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.extraLarge)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Text(p.nombre, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun FilaFotos(prendas: List<PrendaArmar>, urls: Map<String, String>, etiquetas: Boolean = false) {
    val ancho = if (etiquetas) 78.dp else 68.dp
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(prendas, key = { it.id }) { p ->
            Column(Modifier.width(ancho), horizontalAlignment = Alignment.CenterHorizontally) {
                if (etiquetas) Text(PasosArmar.ETIQUETA[p.grupo] ?: p.grupo, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(MaterialTheme.shapes.extraSmall)) {
                    FotoPrenda(p.fotoPath, p.fotoPath?.let { urls[it] }, p.nombre, p.colores.firstOrNull(), p.categoria, Modifier.fillMaxSize())
                }
                Text(p.nombre, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Resumen(e: EstadoArmar, vm: ArmarViewModel, onVerCalendario: (String) -> Unit) {
    var elegirFecha by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Tarjeta {
            Text("Tu pinta", style = MaterialTheme.typography.titleLarge)
            FilaFotos(e.eleccion.prendas, e.urls, etiquetas = true)
            if (e.analizando) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            e.notas.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
        Tarjeta {
            Text("¿Cómo se ve puesta?", style = MaterialTheme.typography.titleLarge)
            VistaPinta(
                piezas = e.eleccion.prendas.map { PiezaVista(it.grupo, it.nombre, it.colores, it.fotoPath, it.categoria) },
                urls = e.urls,
                vistaUrlInicial = null,
                asegurarOutfit = vm::outfitParaVista,
            )
        }
        Tarjeta {
            Text("Lo que dice la IA", style = MaterialTheme.typography.titleLarge)
            when {
                e.opinando -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.heightIn(max = 20.dp))
                    Text("La IA está mirando tu pinta…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                e.opinion != null -> Text(ReglasArmar.textoPlano(e.opinion))
                e.errorOpinion != null -> {
                    Text(e.errorOpinion, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(vm::reintentarOpinion, shape = MaterialTheme.shapes.small) { Text("Intentar de nuevo") }
                }
            }
        }
        Tarjeta {
            Text("Guardarla para un día", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton({ elegirFecha = true }, shape = MaterialTheme.shapes.small, modifier = Modifier.weight(1f)) {
                    Text(ReglasArmar.fechaLarga(e.fechaPlan))
                }
            }
            if (e.planearOtroDia) {
                BotonDegradado("Guardar para ${ReglasArmar.nombreDia(e.para.fecha!!, e.hoy)}", vm::planear, Modifier.fillMaxWidth(),
                    cargando = e.guardando, habilitado = !e.guardando)
            } else {
                OutlinedButton(vm::planear, enabled = !e.guardando, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                    Text("Guardar en el calendario")
                }
            }
        }
        if (!e.planearOtroDia) {
            BotonDegradado(
                if (e.puesta) "✓ Puesta hoy" else "Me la pongo hoy", vm::ponerHoy, Modifier.fillMaxWidth(),
                cargando = e.guardando, habilitado = !e.guardando && !e.puesta,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(vm::guardarFavorita, enabled = !e.guardando && !e.favorita, shape = MaterialTheme.shapes.small) {
                Text(if (e.favorita) "★ Guardada como favorita" else "☆ Guardar como favorita")
            }
            OutlinedButton({ vm.irA(0) }, shape = MaterialTheme.shapes.small) { Text("Cambiar algo") }
            TextButton(vm::reiniciar) { Text("Empezar de nuevo") }
        }
        e.mensaje?.let {
            Text(it, color = if (e.mensajeOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        }
        e.planeadaPara?.let { fecha -> TextButton({ onVerCalendario(fecha) }) { Text("Ver en el calendario →") } }
    }

    if (elegirFecha) {
        val hoyMs = LocalDate.parse(e.hoy).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val estadoFecha = rememberDatePickerState(
            initialSelectedDateMillis = LocalDate.parse(e.fechaPlan).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= hoyMs
            },
        )
        DatePickerDialog(
            onDismissRequest = { elegirFecha = false },
            confirmButton = {
                TextButton({
                    estadoFecha.selectedDateMillis?.let { ms ->
                        vm.fechaPlan(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate().toString())
                    }
                    elegirFecha = false
                }) { Text("Listo") }
            },
            dismissButton = { TextButton({ elegirFecha = false }) { Text("Cancelar") } },
        ) { DatePicker(state = estadoFecha) }
    }
}
