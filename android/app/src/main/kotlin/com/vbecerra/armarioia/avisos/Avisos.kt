package com.vbecerra.armarioia.avisos

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.vbecerra.armarioia.ArmarioApp
import com.vbecerra.armarioia.MainActivity
import com.vbecerra.armarioia.R
import com.vbecerra.armarioia.datos.ReglasAviso
import com.vbecerra.armarioia.ui.componentes.ReglasLavanderia
import com.vbecerra.armarioia.ui.widget.ReceptorWidgetHoy
import com.vbecerra.armarioia.ui.widget.WidgetHoy
import java.io.IOException
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

/**
 * Avisos y widget de Hoy: programa los trabajos de WorkManager y publica las notificaciones.
 * Sin alarmas exactas (no hace falta ese permiso): el aviso puede llegar unos minutos tarde.
 */
object Avisos {
    const val CANAL = "pinta_del_dia"
    private const val ID_MANANA = 1001
    private const val ID_NOCHE = 1002
    const val ID_LAVANDERIA = 1003
    private const val TRABAJO_LAVANDERIA = "aviso-lavanderia"

    private const val TRABAJO_MANANA = "aviso-manana"
    private const val TRABAJO_NOCHE = "aviso-noche"
    private const val TRABAJO_WIDGET = "widget-periodico"
    private const val TRABAJO_WIDGET_AHORA = "widget-ahora"

    private val conRed = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun crearCanal(contexto: Context) {
        val canal = NotificationChannel(CANAL, "Tu pinta del día", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "El clima y la pinta de la mañana, y el recordatorio para planear la de mañana."
            setShowBadge(false)
        }
        contexto.getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
    }

    /** ¿Se pueden mostrar notificaciones? (permiso en Android 13+ y canal activo). */
    fun permitidas(contexto: Context): Boolean {
        val permiso = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return permiso && NotificationManagerCompat.from(contexto).areNotificationsEnabled()
    }

    /** Programa (o cancela) los avisos según Ajustes. Se llama al abrir la app y al cambiar los ajustes. */
    fun programar(contexto: Context, manana: Boolean, hora: LocalTime, noche: Boolean, lavanderia: Boolean = false) {
        val wm = WorkManager.getInstance(contexto)
        val ahora = LocalDateTime.now()
        if (lavanderia) {
            val pedido = PeriodicWorkRequestBuilder<TrabajoDia>(7, TimeUnit.DAYS)
                .setInitialDelay(ReglasAviso.retrasoSemanal(ahora, java.time.DayOfWeek.SATURDAY, LocalTime.of(10, 0)).toMinutes(), TimeUnit.MINUTES)
                .setConstraints(conRed)
                .setInputData(workDataOf(TrabajoDia.TIPO to TrabajoDia.LAVANDERIA))
                .build()
            wm.enqueueUniquePeriodicWork(TRABAJO_LAVANDERIA, ExistingPeriodicWorkPolicy.UPDATE, pedido)
        } else {
            wm.cancelUniqueWork(TRABAJO_LAVANDERIA)
        }
        if (manana) {
            val pedido = PeriodicWorkRequestBuilder<TrabajoDia>(24, TimeUnit.HOURS)
                .setInitialDelay(ReglasAviso.retraso(ahora, hora).toMinutes(), TimeUnit.MINUTES)
                .setInputData(workDataOf(TrabajoDia.TIPO to TrabajoDia.MANANA))
                .build()
            wm.enqueueUniquePeriodicWork(TRABAJO_MANANA, ExistingPeriodicWorkPolicy.UPDATE, pedido)
        } else {
            wm.cancelUniqueWork(TRABAJO_MANANA)
        }
        if (noche) {
            val pedido = PeriodicWorkRequestBuilder<TrabajoDia>(24, TimeUnit.HOURS)
                .setInitialDelay(ReglasAviso.retraso(ahora, ReglasAviso.HORA_NOCHE).toMinutes(), TimeUnit.MINUTES)
                .setInputData(workDataOf(TrabajoDia.TIPO to TrabajoDia.NOCHE))
                .build()
            wm.enqueueUniquePeriodicWork(TRABAJO_NOCHE, ExistingPeriodicWorkPolicy.UPDATE, pedido)
        } else {
            wm.cancelUniqueWork(TRABAJO_NOCHE)
        }
    }

    /** "Probar ahora" en Ajustes: el aviso de la mañana de una vez. */
    fun probarAviso(contexto: Context) {
        val pedido = OneTimeWorkRequestBuilder<TrabajoDia>()
            .setInputData(workDataOf(TrabajoDia.TIPO to TrabajoDia.MANANA, TrabajoDia.PRUEBA to true))
            .build()
        WorkManager.getInstance(contexto).enqueueUniqueWork("aviso-prueba", ExistingWorkPolicy.REPLACE, pedido)
    }

    private fun hayWidgets(contexto: Context): Boolean =
        AppWidgetManager.getInstance(contexto)
            .getAppWidgetIds(ComponentName(contexto, ReceptorWidgetHoy::class.java)).isNotEmpty()

    /** Refresca el widget ya (si hay alguno en la pantalla de inicio). */
    fun actualizarWidget(contexto: Context) {
        if (!hayWidgets(contexto)) return
        val pedido = OneTimeWorkRequestBuilder<TrabajoDia>()
            .setConstraints(conRed)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setInputData(workDataOf(TrabajoDia.TIPO to TrabajoDia.WIDGET))
            .build()
        WorkManager.getInstance(contexto).enqueueUniqueWork(TRABAJO_WIDGET_AHORA, ExistingWorkPolicy.REPLACE, pedido)
    }

    /** Mientras haya widgets: refresco cada 3 horas (el clima cambia durante el día). */
    fun programarWidget(contexto: Context) {
        val pedido = PeriodicWorkRequestBuilder<TrabajoDia>(3, TimeUnit.HOURS)
            .setConstraints(conRed)
            .setInputData(workDataOf(TrabajoDia.TIPO to TrabajoDia.WIDGET))
            .build()
        WorkManager.getInstance(contexto).enqueueUniquePeriodicWork(TRABAJO_WIDGET, ExistingPeriodicWorkPolicy.KEEP, pedido)
    }

    fun cancelarWidget(contexto: Context) = WorkManager.getInstance(contexto).cancelUniqueWork(TRABAJO_WIDGET)

    // El permiso se revisa con permitidas(), que lint no reconoce.
    @SuppressLint("MissingPermission")
    fun notificar(contexto: Context, manana: Boolean, titulo: String, texto: String) =
        notificar(contexto, if (manana) ID_MANANA else ID_NOCHE, titulo, texto)

    // El permiso se revisa con permitidas(), que lint no reconoce.
    @SuppressLint("MissingPermission")
    fun notificar(contexto: Context, id: Int, titulo: String, texto: String) {
        if (!permitidas(contexto)) return
        val abrir = PendingIntent.getActivity(
            contexto, id,
            Intent(contexto, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val aviso = NotificationCompat.Builder(contexto, CANAL)
            .setSmallIcon(R.drawable.ic_marca_percha)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        try {
            NotificationManagerCompat.from(contexto).notify(id, aviso)
        } catch (e: SecurityException) {
            // El permiso se quitó justo ahora: no hay nada que mostrar.
        }
    }
}

/** Un solo trabajo para el widget, el aviso de la mañana y el de la noche. */
class TrabajoDia(contexto: Context, parametros: WorkerParameters) : CoroutineWorker(contexto, parametros) {

    override suspend fun doWork(): Result {
        val app = applicationContext as ArmarioApp
        val c = app.contenedor
        val prueba = inputData.getBoolean(PRUEBA, false)
        return when (inputData.getString(TIPO)) {
            LAVANDERIA -> {
                if (!c.preferencias.avisoLavanderia.first() || !c.resumenDia.conSesion()) return Result.success()
                runCatching { c.armario.recargar() }.onFailure { return if (runAttemptCount < 3) Result.retry() else Result.success() }
                val hoy = java.time.LocalDate.now(java.time.ZoneId.of("America/Bogota"))
                val viejas = c.armario.armario.value.prendas.filter {
                    it.estado == "lavanderia" && (ReglasLavanderia.diasEnLavanderia(it.estadoDesde, hoy) ?: 0) >= 5
                }
                ReglasAviso.avisoLavanderia(viejas.map { it.nombre })?.let { (titulo, texto) -> Avisos.notificar(app, Avisos.ID_LAVANDERIA, titulo, texto) }
                Result.success()
            }
            NOCHE -> {
                if (!c.preferencias.avisoNoche.first() || !c.resumenDia.conSesion()) return Result.success()
                val hay = c.resumenDia.hayPintaManana() ?: return Result.success()
                ReglasAviso.avisoNoche(hay)?.let { (titulo, texto) -> Avisos.notificar(app, false, titulo, texto) }
                Result.success()
            }
            MANANA -> {
                if (!prueba && !c.preferencias.avisoManana.first()) return Result.success()
                val resumen = try {
                    c.resumenDia.actualizar()
                } catch (e: IOException) {
                    // Sin red: si ya había un resumen de hoy se usa; si no, no se avisa nada inventado.
                    c.resumenDia.leer()?.takeUnless { ReglasAviso.vencido(it, c.resumenDia.hoy()) }
                }
                WidgetHoy.refrescar(app)
                if (resumen != null && resumen.conSesion) {
                    val (titulo, texto) = ReglasAviso.avisoManana(resumen)
                    Avisos.notificar(app, true, titulo, texto)
                }
                Result.success()
            }
            else -> try {
                c.resumenDia.actualizar()
                WidgetHoy.refrescar(app)
                Result.success()
            } catch (e: IOException) {
                if (runAttemptCount < 3) Result.retry() else Result.success()
            }
        }
    }

    companion object {
        const val TIPO = "tipo"
        const val PRUEBA = "prueba"
        const val WIDGET = "widget"
        const val MANANA = "manana"
        const val NOCHE = "noche"
        const val LAVANDERIA = "lavanderia"
    }
}
