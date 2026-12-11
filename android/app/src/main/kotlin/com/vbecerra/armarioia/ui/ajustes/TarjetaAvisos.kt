package com.vbecerra.armarioia.ui.ajustes

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.vbecerra.armarioia.avisos.Avisos
import com.vbecerra.armarioia.datos.ReglasAviso
import com.vbecerra.armarioia.ui.componentes.Tarjeta
import com.vbecerra.armarioia.ui.widget.ReceptorWidgetHoy

/** Ajustes › Avisos: aviso de la mañana, recordatorio de la noche y el widget de Hoy. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TarjetaAvisos(
    manana: Boolean,
    hora: String,
    noche: Boolean,
    onManana: (Boolean) -> Unit,
    onHora: (Int, Int) -> Unit,
    onNoche: (Boolean) -> Unit,
    lavanderia: Boolean = false,
    onLavanderia: (Boolean) -> Unit = {},
) {
    val contexto = LocalContext.current
    var aviso by remember { mutableStateOf<String?>(null) }
    var abrirAjustesSistema by remember { mutableStateOf(false) }
    var verReloj by rememberSaveable { mutableStateOf(false) }
    // Qué hacer cuando la persona responda al permiso (activar un aviso o mandar el de prueba).
    var alConceder by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun sinPermiso() {
        aviso = "Las notificaciones de Armario IA están apagadas. Actívalas en los ajustes del teléfono."
        abrirAjustesSistema = true
    }

    val pedirPermiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        if (concedido && Avisos.permitidas(contexto)) alConceder?.invoke() else sinPermiso()
        alConceder = null
    }

    /** Hace [accion] si se pueden mostrar notificaciones; si no, pide el permiso o explica cómo activarlas. */
    fun conPermiso(accion: () -> Unit) {
        aviso = null
        abrirAjustesSistema = false
        val falta = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        when {
            Avisos.permitidas(contexto) -> accion()
            falta -> { alConceder = accion; pedirPermiso.launch(Manifest.permission.POST_NOTIFICATIONS) }
            else -> sinPermiso()
        }
    }

    val horaElegida = ReglasAviso.leerHora(hora)

    Tarjeta {
        Text("Avisos", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Interruptor(
            "Aviso de la mañana",
            "A las ${ReglasAviso.mostrarHora(horaElegida)}: el clima y la pinta que dejaste lista.",
            manana,
        ) { v -> if (v) conPermiso { onManana(true) } else onManana(false) }
        if (manana) {
            OutlinedButton({ verReloj = true }, shape = MaterialTheme.shapes.small) {
                Text("Cambiar la hora (${ReglasAviso.mostrarHora(horaElegida)})")
            }
        }
        Interruptor(
            "Recordarme planear mañana",
            "A las 8 p. m., solo si no tienes nada planeado para el día siguiente.",
            noche,
        ) { v -> if (v) conPermiso { onNoche(true) } else onNoche(false) }
        Interruptor(
            "Recordarme la lavandería",
            "Los sábados a las 10 a. m., solo si tienes prendas en la lavandería hace 5 días o más.",
            lavanderia,
        ) { v -> if (v) conPermiso { onLavanderia(true) } else onLavanderia(false) }
        TextButton({
            conPermiso {
                Avisos.probarAviso(contexto)
                aviso = "Listo: en unos segundos llega un aviso de prueba."
            }
        }) { Text("Enviar un aviso de prueba") }
        aviso?.let {
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        if (abrirAjustesSistema) {
            OutlinedButton({
                contexto.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, contexto.packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }, shape = MaterialTheme.shapes.small) { Text("Abrir ajustes de notificaciones") }
        }

        HorizontalDivider()
        Text("Widget de Hoy", style = MaterialTheme.typography.titleMedium)
        Text(
            "Muestra en la pantalla de inicio el clima y tu pinta del día. Se actualiza solo.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val gestor = remember(contexto) { AppWidgetManager.getInstance(contexto) }
        if (gestor.isRequestPinAppWidgetSupported) {
            OutlinedButton({
                gestor.requestPinAppWidget(ComponentName(contexto, ReceptorWidgetHoy::class.java), null, null)
            }, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                Text("Agregar el widget a la pantalla de inicio")
            }
        } else {
            Text(
                "Mantén pulsada la pantalla de inicio › Widgets › Armario IA › Hoy.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (verReloj) {
        val estadoReloj = rememberTimePickerState(horaElegida.hour, horaElegida.minute, is24Hour = false)
        AlertDialog(
            onDismissRequest = { verReloj = false },
            title = { Text("Hora del aviso") },
            text = { TimePicker(estadoReloj) },
            confirmButton = {
                TextButton({
                    onHora(estadoReloj.hour, estadoReloj.minute)
                    verReloj = false
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton({ verReloj = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Interruptor(titulo: String, detalle: String, activo: Boolean, onCambio: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.bodyLarge)
            Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = activo, onCheckedChange = onCambio)
    }
}
