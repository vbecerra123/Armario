package com.vbecerra.armarioia.ui.ajustes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.Scope
import com.vbecerra.armarioia.BuildConfig
import com.vbecerra.armarioia.datos.ALCANCES_GOOGLE_CALENDAR
import com.vbecerra.armarioia.datos.Catalogos
import com.vbecerra.armarioia.ui.componentes.BotonDegradado
import com.vbecerra.armarioia.ui.componentes.Chip
import com.vbecerra.armarioia.ui.componentes.Tarjeta
import com.vbecerra.armarioia.ui.theme.PALETAS_FONDO
import kotlinx.coroutines.launch

/** Ajustes (docs/ajustes.html): las mismas tarjetas que la web. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PantallaAjustes(
    onAsistente: () -> Unit,
    onHistorial: () -> Unit,
    modifier: Modifier = Modifier,
    onViajes: () -> Unit = {},
    onRetos: () -> Unit = {},
    vm: AjustesViewModel = viewModel(factory = AjustesViewModel.Fabrica),
) {
    val e by vm.estado.collectAsStateWithLifecycle()
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    val googleClient = remember(contexto) { Identity.getAuthorizationClient(contexto) }
    val googleScopes = remember { ALCANCES_GOOGLE_CALENDAR.map(::Scope) }
    val urlMcp = BuildConfig.SUPABASE_URL + ReglasAjustes.URL_MCP_RUTA
    var avisoCopia by rememberSaveable { mutableStateOf<String?>(null) }
    var avisoExportar by rememberSaveable { mutableStateOf<String?>(null) }
    var avisoGoogle by rememberSaveable { mutableStateOf<String?>(null) }
    var revocandoGoogle by rememberSaveable { mutableStateOf(false) }

    // "Descargar mis datos (JSON)": la persona elige dónde guardar el archivo.
    val guardarArchivo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        alcance.launch {
            avisoExportar = try {
                val texto = vm.exportar()
                contexto.contentResolver.openOutputStream(uri)?.use { it.write(texto.toByteArray()) }
                "Listo: tus datos quedaron guardados."
            } catch (ex: Exception) {
                ex.message ?: "No pude exportar tus datos."
            }
        }
    }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column {
                Text("Ajustes", style = MaterialTheme.typography.headlineMedium)
                Text("Tu perfil, la app y tus conexiones.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // Encabezado con avatar
        item {
            Tarjeta {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.size(56.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                        Text(e.nombre.trim().take(1).uppercase().ifEmpty { "·" }, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                    }
                    Column {
                        Text(if (e.cargando) "Cargando…" else e.nombre, style = MaterialTheme.typography.titleLarge)
                        Text(listOf(e.correo, e.perfil.ciudad).filter { it.isNotBlank() }.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        // Perfil
        item {
            Tarjeta {
                Titulo("Perfil")
                Campo("Apodo", e.apodo, vm::apodo, "¿Cómo te llamamos?")
                Campo("Ciudad (para el clima)", e.ciudad, vm::ciudad, "Ej. Bogotá…")
                Campo("Tu estilo (con tus palabras: el asistente lo tiene en cuenta)", e.estilo, vm::estilo,
                    "Ej. Casual y cómodo entre semana, arreglado los viernes…", lineas = 3)
                Aviso(e, "perfil")
                BotonDegradado("Guardar perfil", vm::guardarPerfil, Modifier.fillMaxWidth(), cargando = e.ocupado == "perfil", habilitado = e.ocupado == null)
            }
        }
        // Colores
        item {
            Tarjeta {
                Titulo("Colores")
                Etiqueta("Me encantan")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (Catalogos.COLORES.map { it.first } + e.favoritos.filter { Catalogos.muestra(it) == null }).forEach { c ->
                        Chip(c, c in e.favoritos, { vm.alternarFavorito(c) })
                    }
                }
                Etiqueta("Prefiero evitarlos")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (Catalogos.COLORES.map { it.first } + e.evitar.filter { Catalogos.muestra(it) == null }).forEach { c ->
                        Chip(c, c in e.evitar, { vm.alternarEvitar(c) })
                    }
                }
                Aviso(e, "colores")
                BotonDegradado("Guardar colores", vm::guardarColores, Modifier.fillMaxWidth(), cargando = e.ocupado == "colores", habilitado = e.ocupado == null)
            }
        }
        // Apariencia
        item {
            Tarjeta {
                Titulo("Apariencia")
                Etiqueta("Tema")
                Segmentado(listOf("sistema" to "Automático", "claro" to "Claro", "oscuro" to "Oscuro"), e.tema) { vm.tema(it) }
                Etiqueta("Colores de la app")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PALETAS_FONDO.forEach { paleta ->
                        FilterChip(
                            selected = e.paleta == paleta.id,
                            onClick = { vm.paleta(paleta.id) },
                            label = { Text(paleta.nombre) },
                            leadingIcon = {
                                Box(
                                    Modifier.size(14.dp)
                                        .background(paleta.muestra, CircleShape)
                                        .border(1.dp, Color.Black.copy(alpha = 0.2f), CircleShape),
                                )
                            },
                            shape = MaterialTheme.shapes.extraLarge,
                        )
                    }
                }
                Text(
                    "Se guarda en este teléfono y funciona con el tema claro u oscuro.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // Avisos y widget
        item {
            TarjetaAvisos(
                manana = e.avisoManana, hora = e.horaAviso, noche = e.avisoNoche,
                onManana = { vm.avisoManana(it) }, onHora = { h, m -> vm.horaAviso(h, m) }, onNoche = { vm.avisoNoche(it) },
                lavanderia = e.avisoLavanderia, onLavanderia = { vm.avisoLavanderia(it) },
            )
        }
        // Google Calendar
        item {
            Tarjeta {
                Titulo("Google Calendar")
                Text(
                    "La conexión se recupera automáticamente al abrir Calendario. Desde aquí puedes revocar el permiso de lectura.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = {
                        revocandoGoogle = true
                        avisoGoogle = null
                        // Aunque Google tarde o falle, la app deja de reconectarse sola.
                        vm.olvidarGoogleCalendar()
                        val solicitud = RevokeAccessRequest.builder().setScopes(googleScopes).build()
                        googleClient.revokeAccess(solicitud)
                            .addOnSuccessListener {
                                revocandoGoogle = false
                                avisoGoogle = "Google Calendar desconectado. Puedes volver a conectarlo desde Calendario."
                            }
                            .addOnFailureListener { err ->
                                revocandoGoogle = false
                                avisoGoogle = err.message ?: "No se pudo revocar el acceso a Google Calendar."
                            }
                    },
                    enabled = !revocandoGoogle,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (revocandoGoogle) "Desconectando…" else "Desconectar Google Calendar")
                }
                avisoGoogle?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        // Asistente
        item {
            Tarjeta {
                Titulo("Asistente")
                Dato("Estado", e.estadoAsistente)
                Etiqueta("Respuestas")
                Segmentado(listOf("breve" to "Cortas", "detallada" to "Detalladas"), e.detalle) { vm.detalle(it) }
                OutlinedButton(onAsistente, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) { Text("Abrir el asistente") }
            }
        }
        // Claude
        item {
            Tarjeta {
                Titulo("Conectar con Claude")
                Text("Usa tu armario también desde claude.ai, en el computador o el celular.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(urlMcp, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.extraSmall).padding(10.dp))
                OutlinedButton({ copiar(contexto, urlMcp); avisoCopia = "Copiado" }, shape = MaterialTheme.shapes.small) { Text("Copiar URL del conector") }
                avisoCopia?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
                Text("1. En claude.ai: Configuración › Conectores › Agregar conector personalizado.\n" +
                    "2. Nombre: Armario. Pega la URL y pulsa Conectar.\n" +
                    "3. Entra con esta misma cuenta y pulsa Permitir.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        // Cuenta
        item {
            Tarjeta {
                Titulo("Cuenta y seguridad")
                Dato("Correo", e.correo)
                Dato("Entraste con", e.proveedor)
                Dato("Miembro desde", e.desde)
                OutlinedTextField(
                    value = e.clave, onValueChange = vm::clave, label = { Text("Nueva contraseña") }, placeholder = { Text("Mínimo 8 caracteres") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth(),
                )
                Aviso(e, "clave")
                OutlinedButton(vm::cambiarClave, enabled = e.ocupado == null, shape = MaterialTheme.shapes.small) { Text("Cambiar contraseña") }
                OutlinedButton(
                    { vm.salir() }, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                ) { Text("Cerrar sesión", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) }
            }
        }
        // Datos
        item {
            var verEliminar by rememberSaveable { mutableStateOf(false) }
            Tarjeta {
                Titulo("Tus datos")
                Dato("Prendas", e.resumen?.prendas?.toString() ?: "–")
                Dato("Outfits usados", e.resumen?.usos?.toString() ?: "–")
                Dato("Favoritas", e.resumen?.favoritas?.toString() ?: "–")
                OutlinedButton(onHistorial, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) { Text("Ver mi historial") }
                OutlinedButton(onViajes, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) { Text("Mis viajes y maletas") }
                OutlinedButton(onRetos, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) { Text("Mis retos y rachas") }
                OutlinedButton({ guardarArchivo.launch("armario-${java.time.LocalDate.now()}.json") }, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                    Text("Descargar mis datos (JSON)")
                }
                avisoExportar?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                TextButton({ verEliminar = !verEliminar }) { Text("Eliminar mi cuenta", color = MaterialTheme.colorScheme.error) }
                if (verEliminar) {
                    Text("Borra para siempre tu cuenta, tus prendas, fotos, outfits e historial. No se puede deshacer. " +
                        "Si quieres, primero descarga tus datos. Para confirmar, escribe ELIMINAR.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(e.confirmarEliminar, vm::confirmarEliminar, label = { Text("Confirmación") }, placeholder = { Text("ELIMINAR") },
                        singleLine = true, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth())
                    Aviso(e, "eliminar")
                    OutlinedButton(
                        vm::eliminarCuenta, enabled = e.ocupado == null, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                    ) { Text(if (e.ocupado == "eliminar") "Eliminando…" else "Eliminar mi cuenta para siempre", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

private fun copiar(contexto: Context, texto: String) {
    (contexto.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("URL del conector", texto))
}

@Composable private fun Titulo(texto: String) =
    Text(texto, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)

@Composable private fun Etiqueta(t: String) = Text(t, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable private fun Dato(etiqueta: String, valor: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(etiqueta, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(valor, fontWeight = FontWeight.SemiBold)
    }
}

@Composable private fun Campo(etiqueta: String, valor: String, onCambio: (String) -> Unit, placeholder: String, lineas: Int = 1) {
    OutlinedTextField(valor, onCambio, label = { Text(etiqueta) }, placeholder = { Text(placeholder) },
        singleLine = lineas == 1, minLines = lineas, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth())
}

@Composable private fun Aviso(e: EstadoAjustes, tarjeta: String) {
    e.avisos[tarjeta]?.let { (texto, ok) -> Text(texto, color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
}

@Composable private fun Segmentado(opciones: List<Pair<String, String>>, valor: String, onElegir: (String) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        opciones.forEachIndexed { i, (v, texto) ->
            SegmentedButton(selected = v == valor, onClick = { onElegir(v) }, shape = SegmentedButtonDefaults.itemShape(i, opciones.size)) { Text(texto) }
        }
    }
}
