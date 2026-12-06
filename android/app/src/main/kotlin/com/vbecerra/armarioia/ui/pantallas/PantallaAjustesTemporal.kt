package com.vbecerra.armarioia.ui.pantallas

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.vbecerra.armarioia.ui.theme.ArmarioIATheme

/** Ajustes provisional (Fase 1): quién inició sesión y el botón para salir. La pantalla completa llega en la Fase 8. */
@Composable
fun PantallaAjustesTemporal(correo: String?, onSalir: () -> Unit, modifier: Modifier = Modifier) {
    var confirmar by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Ajustes", style = MaterialTheme.typography.headlineMedium)
        Card(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Cuenta", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (correo != null) "Sesión iniciada como $correo" else "Sesión iniciada",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // `.boton-peligro` de la web
                OutlinedButton(
                    onClick = { confirmar = true },
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Cerrar sesión", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text(
            "El resto de los ajustes llega en la Fase 8.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }

    if (confirmar) {
        AlertDialog(
            onDismissRequest = { confirmar = false },
            title = { Text("¿Cerrar sesión?") },
            text = { Text("Tendrás que entrar de nuevo con tu correo y contraseña.") },
            confirmButton = {
                TextButton(onClick = { confirmar = false; onSalir() }) {
                    Text("Cerrar sesión", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Cancelar") } },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun AjustesTemporalPreview() {
    ArmarioIATheme { PantallaAjustesTemporal(correo = "ana@correo.com", onSalir = {}) }
}
