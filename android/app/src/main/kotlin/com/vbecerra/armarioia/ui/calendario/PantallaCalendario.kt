package com.vbecerra.armarioia.ui.calendario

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.vbecerra.armarioia.datos.OutfitCal
import com.vbecerra.armarioia.datos.ReglasCalendario
import com.vbecerra.armarioia.ui.armar.FotosPinta
import com.vbecerra.armarioia.ui.componentes.BotonDegradado
import com.vbecerra.armarioia.ui.componentes.Tarjeta
import com.vbecerra.armarioia.ui.vista.PiezaVista
import com.vbecerra.armarioia.ui.vista.VistaPinta
import java.time.LocalDate

private val VERDE = Color(0xFF059669)

@Composable
fun PantallaCalendario(
    dia: String?,
    onArmarPara: (fecha: String) -> Unit,
    onElegirDeMisPintas: (fecha: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm: CalendarioViewModel = viewModel(key = "calendario-$dia", factory = CalendarioViewModel.fabrica(dia))
    val e by vm.estado.collectAsStateWithLifecycle()

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text("Calendario", style = MaterialTheme.typography.headlineMedium)
                Text("Tus planes y la pinta que tienes lista para cada día.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { Mes(e, vm) }
        item { Dia(e, vm, onArmarPara, onElegirDeMisPintas) }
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

/** Vista de mes: L a D, cada día con su miniatura y puntos (pinta planeada, pinta usada). */
@Composable
private fun Mes(e: EstadoCalendario, vm: CalendarioViewModel) {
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
                semana.forEach { d -> DiaMes(d, e, Modifier.weight(1f)) { vm.elegir(d.toString()) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Punto(MaterialTheme.colorScheme.primary); Text("pinta planeada", style = MaterialTheme.typography.bodySmall)
            Punto(VERDE); Text("pinta usada", style = MaterialTheme.typography.bodySmall)
        }
        e.mensaje?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun DiaMes(d: LocalDate, e: EstadoCalendario, modifier: Modifier, onClick: () -> Unit) {
    val f = d.toString()
    val pl = e.planeadasDe(f).size
    val us = e.usadasDe(f).size
    val elegido = f == e.elegido
    val etiqueta = listOfNotNull(
        ReglasCalendario.tituloDia(f, e.hoy),
        if (pl > 0) "$pl pintas planeadas" else null,
        if (us > 0) "pinta usada" else null,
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
            repeat(minOf(pl, 2)) { Punto(MaterialTheme.colorScheme.primary) }
            if (us > 0) Punto(VERDE)
        }
    }
}

@Composable
private fun Punto(color: Color) = Box(Modifier.size(6.dp).background(color, CircleShape))

/** El día elegido: pintas planeadas, lo que se puso, y armar o elegir una pinta si es hoy o después. */
@Composable
private fun Dia(e: EstadoCalendario, vm: CalendarioViewModel, onArmarPara: (String) -> Unit, onElegir: (String) -> Unit) {
    val planDia = e.planeadasDe(e.elegido)
    val usadasDia = e.usadasDe(e.elegido)
    Tarjeta {
        Text(ReglasCalendario.tituloDia(e.elegido, e.hoy).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleLarge)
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
            BotonDegradado("✨ Armar una pinta para este día", { onArmarPara(e.elegido) }, Modifier.fillMaxWidth())
            OutlinedButton({ onElegir(e.elegido) }, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) { Text("Elegir de Mis pintas") }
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
