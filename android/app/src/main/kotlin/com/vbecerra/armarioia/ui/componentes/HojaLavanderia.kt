package com.vbecerra.armarioia.ui.componentes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp

/** Una prenda que se puede mandar a lavar (o que ya está en la lavandería). */
data class PrendaLavar(val id: String, val nombre: String, val grupo: String)

/** Lógica pura de la lavandería (probada con pruebas unitarias). */
object ReglasLavanderia {
    /** Después de "Me lo pongo": la ropa marcada por defecto; calzado y accesorios no. */
    fun marcadasPorDefecto(prendas: List<PrendaLavar>): Set<String> =
        prendas.filter { it.grupo !in setOf("calzado", "accesorio") }.map { it.id }.toSet()

    /** ¿Hace cuántos días está en la lavandería? (para el recordatorio). Null si no se sabe. */
    fun diasEnLavanderia(estadoDesde: String?, hoy: java.time.LocalDate): Long? = runCatching {
        val desde = java.time.OffsetDateTime.parse(estadoDesde).atZoneSameInstant(java.time.ZoneId.of("America/Bogota")).toLocalDate()
        java.time.temporal.ChronoUnit.DAYS.between(desde, hoy)
    }.getOrNull()
}

/**
 * "¿Algo va para lavar?" (después de "Me lo pongo") o "Ya lavé todo" (en Armario): chips con las prendas.
 * [titulo] y [boton] cambian según el caso; [marcadas] son las que salen elegidas al abrir.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HojaLavanderia(
    titulo: String,
    texto: String,
    boton: String,
    prendas: List<PrendaLavar>,
    marcadas: Set<String>,
    onListo: (Set<String>) -> Unit,
    onCerrar: () -> Unit,
) {
    var elegidas by remember(prendas) { mutableStateOf(marcadas) }
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(titulo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(texto, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    prendas.forEach { p ->
                        FilterChip(
                            selected = p.id in elegidas,
                            onClick = { elegidas = if (p.id in elegidas) elegidas - p.id else elegidas + p.id },
                            label = { Text(p.nombre) },
                            shape = MaterialTheme.shapes.extraLarge,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton({ onListo(elegidas) }, enabled = elegidas.isNotEmpty()) { Text(boton) } },
        dismissButton = { TextButton(onCerrar) { Text("Ahora no") } },
    )
}
