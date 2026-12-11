package com.vbecerra.armarioia.ui.componentes

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.datos.PiezaPinta
import com.vbecerra.armarioia.datos.traducir
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Fase 15: compartir una pinta por WhatsApp, Instagram… con el selector del sistema. */
object CompartirPinta {
    const val TEXTO = "¿Qué opinas de esta pinta?"

    /** Guarda la imagen en la caché (carpeta compartir/, se borran las de más de un día) y abre el selector. */
    suspend fun compartir(contexto: Context, jpeg: ByteArray, titulo: String) {
        val archivo = withContext(Dispatchers.IO) {
            val carpeta = File(contexto.cacheDir, "compartir").apply { mkdirs() }
            val haceUnDia = System.currentTimeMillis() - 24 * 60 * 60 * 1000
            carpeta.listFiles()?.filter { it.lastModified() < haceUnDia }?.forEach { it.delete() }
            File(carpeta, "pinta-${System.currentTimeMillis()}.jpg").apply { writeBytes(jpeg) }
        }
        val uri = FileProvider.getUriForFile(contexto, "${contexto.packageName}.fotos", archivo)
        val enviar = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, if (titulo.isBlank()) TEXTO else "$TEXTO ($titulo)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        contexto.startActivity(Intent.createChooser(enviar, "Compartir pinta").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Botón "Compartir" de una pinta (en Hoy, Mis pintas, Armar y el día del Calendario). */
@Composable
fun BotonCompartir(
    titulo: String,
    piezas: List<PiezaPinta>,
    urls: Map<String, String>,
    vistaUrl: String?,
    modifier: Modifier = Modifier,
) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    var preparando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(modifier) {
        OutlinedButton(
            onClick = {
                preparando = true; error = null
                alcance.launch {
                    try {
                        val repo = (contexto.applicationContext as ArmarioApp).contenedor.vista
                        CompartirPinta.compartir(contexto, repo.imagenParaCompartir(piezas, urls, vistaUrl, titulo), titulo)
                    } catch (c: CancellationException) {
                        throw c
                    } catch (e: Exception) {
                        error = traducir(e)
                    } finally {
                        preparando = false
                    }
                }
            },
            enabled = !preparando && piezas.isNotEmpty(),
            shape = MaterialTheme.shapes.small,
        ) { Text(if (preparando) "Preparando…" else "Compartir") }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}
