package com.vbecerra.armarioia.ui.mas

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.vbecerra.armarioia.ui.theme.ArmarioIATheme

private data class ItemMas(val icono: String, val titulo: String, val subtitulo: String, val onClick: () -> Unit)
private data class GrupoMas(val titulo: String, val items: List<ItemMas>)

/**
 * "Más" junta en un solo lugar las herramientas que antes estaban repartidas y escondidas:
 * tres en chips dentro de Mi armario, y tres al fondo del scroll de Ajustes.
 * Se abre siempre desde el mismo ícono en la barra de arriba, en cualquier pantalla.
 */
@Composable
fun PantallaMas(
    onEstadisticas: () -> Unit,
    onMeLoCompro: () -> Unit,
    onDeseos: () -> Unit,
    onSoltar: () -> Unit,
    onHistorial: () -> Unit,
    onViajes: () -> Unit,
    onRetos: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val grupos = listOf(
        GrupoMas(
            "Tu armario",
            listOf(
                ItemMas("📊", "Tu armario en números", "Lo que usas, lo que no, y cuánto te cuesta cada prenda.", onEstadisticas),
                ItemMas("🛍️", "¿Me lo compro?", "Antes de comprar algo, revisa si combina con lo que ya tienes.", onMeLoCompro),
                ItemMas("💭", "Lista de deseos", "Lo que quieres comprar, guardado en un solo lugar.", onDeseos),
                ItemMas("🧹", "¿Las sueltas?", "Prendas que casi no usas: candidatas a donar o vender.", onSoltar),
            ),
        ),
        GrupoMas(
            "Tu actividad",
            listOf(
                ItemMas("🕓", "Mi historial", "Lo que te has puesto, día por día.", onHistorial),
                ItemMas("✈️", "Mis viajes y maletas", "Arma la maleta para tu próximo viaje.", onViajes),
                ItemMas("🔥", "Mis retos y rachas", "Retos para sacarle más partido a tu armario.", onRetos),
            ),
        ),
    )
    ContenidoMas(grupos, modifier)
}

@Composable
private fun ContenidoMas(grupos: List<GrupoMas>, modifier: Modifier = Modifier) {
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Column {
                Text("Más", style = MaterialTheme.typography.headlineMedium)
                Text("Herramientas y datos de tu armario, todo en un solo lugar.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        grupos.forEach { grupo ->
            item {
                Text(
                    grupo.titulo,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                )
            }
            items(grupo.items) { FilaMas(it) }
        }
    }
}

@Composable
private fun FilaMas(item: ItemMas) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
            .clickable(onClickLabel = item.titulo, role = Role.Button, onClick = item.onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) { Text(item.icono) }
        Column(Modifier.weight(1f)) {
            Text(item.titulo, fontWeight = FontWeight.Bold)
            Text(item.subtitulo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Preview(name = "Más", showBackground = true, heightDp = 760)
@Preview(name = "Más · oscuro", showBackground = true, heightDp = 760, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MasPreview() {
    ArmarioIATheme {
        PantallaMas(onEstadisticas = {}, onMeLoCompro = {}, onDeseos = {}, onSoltar = {}, onHistorial = {}, onViajes = {}, onRetos = {})
    }
}
