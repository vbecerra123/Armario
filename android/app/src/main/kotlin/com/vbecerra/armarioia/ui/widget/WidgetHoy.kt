package com.vbecerra.armarioia.ui.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.components.Scaffold
import androidx.glance.appwidget.components.TitleBar
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.MainActivity
import com.vbecerra.armarioia.R
import com.vbecerra.armarioia.avisos.Avisos
import com.vbecerra.armarioia.datos.ReglasAviso
import com.vbecerra.armarioia.datos.ResumenDia
import com.vbecerra.armarioia.ui.theme.esquema
import kotlinx.coroutines.flow.first

/**
 * Widget "Hoy" para la pantalla de inicio: clima del día y la pinta planeada (con su miniatura).
 * Diseño basado en el layout canónico "Text with image" de Glance. Tocarlo abre la app en Hoy.
 * Los datos los prepara `TrabajoDia` (WorkManager) en un archivo; el widget solo los lee.
 */
class WidgetHoy : GlanceAppWidget() {
    // "Exact" dibuja el tamaño real del widget sin guardar varias versiones en memoria del launcher.
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val contenedor = (context.applicationContext as ArmarioApp).contenedor
        val servicio = contenedor.resumenDia
        val paleta = contenedor.preferencias.paleta.first()
        val colores = ColorProviders(light = esquema(paleta, oscuro = false), dark = esquema(paleta, oscuro = true))

        // Si el resumen es de otro día (o no existe), se pide uno nuevo; el widget se redibuja al llegar.
        if (ReglasAviso.vencido(servicio.leer(), servicio.hoy())) Avisos.actualizarWidget(context)

        // Mientras la sesión de Glance sigue viva, update() no vuelve a llamar provideGlance:
        // se relee el archivo cuando cambia la revisión (ver refrescar()).
        var revisionLeida = -1
        var resumen: ResumenDia? = null
        var foto: Bitmap? = null
        provideContent {
            val revision = currentState<Preferences>()[CLAVE_REVISION] ?: 0
            if (revision != revisionLeida) {
                revisionLeida = revision
                resumen = servicio.leer()
                foto = leerImagenWidget(context, servicio.foto)
            }
            GlanceTheme(colors = colores) {
                Contenido(resumen, foto, servicio.hoy())
            }
        }
    }

    companion object {
        private val CLAVE_REVISION = intPreferencesKey("revision")

        /** Vuelve a dibujar todos los widgets con el resumen más reciente. */
        suspend fun refrescar(contexto: Context) {
            val widget = WidgetHoy()
            for (id in GlanceAppWidgetManager(contexto).getGlanceIds(WidgetHoy::class.java)) {
                updateAppWidgetState(contexto, id) { it[CLAVE_REVISION] = (it[CLAVE_REVISION] ?: 0) + 1 }
                widget.update(contexto, id)
            }
        }
    }
}

class ReceptorWidgetHoy : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WidgetHoy()

    /** Primer widget en la pantalla: refresco periódico y uno inmediato. */
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Avisos.programarWidget(context)
        Avisos.actualizarWidget(context)
    }

    /** Se quitó el último widget: ya no hace falta refrescar. */
    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        Avisos.cancelarWidget(context)
    }
}

private val RELLENO = 16.dp

@Composable
private fun Contenido(r: ResumenDia?, foto: Bitmap?, hoy: String) {
    val tamano = LocalSize.current
    val conTitulo = tamano.height >= 180.dp
    Scaffold(
        titleBar = if (conTitulo) {
            {
                TitleBar(
                    startIcon = ImageProvider(R.drawable.ic_marca_percha),
                    title = if (tamano.width >= 230.dp) "Armario IA" else "",
                    iconColor = GlanceTheme.colors.primary,
                    textColor = GlanceTheme.colors.onSurface,
                )
            }
        } else {
            null
        },
        backgroundColor = GlanceTheme.colors.widgetBackground,
        horizontalPadding = RELLENO,
        modifier = GlanceModifier
            .clickable(actionStartActivity<MainActivity>())
            .padding(bottom = RELLENO, top = if (conTitulo) 0.dp else RELLENO),
    ) {
        when {
            r == null -> Textos("Armario IA", "Preparando tu día…", "Toca para abrir la app.")
            !r.conSesion -> Textos("Armario IA", "Entra a Armario IA", "Así verás aquí el clima y tu pinta del día.")
            else -> ConResumen(r, foto, hoy)
        }
    }
}

@Composable
private fun ConResumen(r: ResumenDia, foto: Bitmap?, hoy: String) {
    val tamano = LocalSize.current
    val clima = r.clima?.let { "${it.ciudad.substringBefore(',')} · ${ReglasAviso.climaCorto(it)}" }
        ?: "Clima no disponible"
    val (principal, secundario) = when {
        r.fecha != hoy -> "Actualizando tu día…" to "Toca para abrir Hoy."
        r.pinta != null -> {
            val titulo = (if (r.puesta) "✓ Puesta: " else "Tu pinta: ") + r.pinta
            val otras = if (r.otras > 0) " · y ${r.otras} más" else ""
            titulo to (ReglasAviso.listaPrendas(r.prendas) + otras)
        }
        else -> "¿Qué te pones hoy?" to (r.consejo ?: "Toca para ver sugerencias.")
    }
    val mostrarFoto = foto != null && r.pinta != null && r.fecha == hoy && tamano.width >= 200.dp
    Row(verticalAlignment = Alignment.Vertical.Bottom, modifier = GlanceModifier.fillMaxSize()) {
        Textos(clima, principal, secundario, GlanceModifier.defaultWeight().fillMaxHeight())
        if (mostrarFoto) {
            Spacer(GlanceModifier.width(12.dp))
            Image(
                provider = ImageProvider(foto),
                contentDescription = "Tu pinta de hoy",
                contentScale = ContentScale.Crop,
                modifier = GlanceModifier.fillMaxHeight().width((tamano.width * 0.36f).coerceAtMost(150.dp)).cornerRadius(16.dp),
            )
        }
    }
}

@Composable
private fun Textos(leyenda: String, principal: String, secundario: String, modifier: GlanceModifier = GlanceModifier.fillMaxSize()) {
    val alto = LocalSize.current.height >= 180.dp
    Column(verticalAlignment = Alignment.Vertical.Bottom, modifier = modifier) {
        Text(
            leyenda, maxLines = 1,
            style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium),
            modifier = GlanceModifier.fillMaxWidth(),
        )
        Spacer(GlanceModifier.height(4.dp))
        Text(
            principal, maxLines = 2,
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = if (alto) 18.sp else 16.sp, fontWeight = FontWeight.Medium),
        )
        if (secundario.isNotBlank()) {
            Spacer(GlanceModifier.height(4.dp))
            Text(
                secundario, maxLines = if (alto) 4 else 2,
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
            )
        }
    }
}
