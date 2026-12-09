package com.vbecerra.armarioia.datos

import android.content.Context
import android.location.Criteria
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import java.util.function.Consumer
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Obtiene una ubicación de una sola vez; no la persiste ni solicita acceso en segundo plano. */
object UbicacionActual {
    suspend fun obtener(contexto: Context): CoordenadasActuales? = withTimeoutOrNull(12_000) {
        suspendCancellableCoroutine { continuacion ->
            val gestor = contexto.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val proveedor = try {
                gestor.getBestProvider(Criteria().apply { accuracy = Criteria.ACCURACY_COARSE }, true)
            } catch (_: SecurityException) {
                continuacion.resume(null)
                return@suspendCancellableCoroutine
            }
            if (proveedor == null) {
                continuacion.resume(null)
                return@suspendCancellableCoroutine
            }

            val terminar: (Location?) -> Unit = { ubicacion ->
                if (continuacion.isActive) continuacion.resume(ubicacion?.let { CoordenadasActuales(it.latitude, it.longitude) })
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val cancelar = CancellationSignal()
                continuacion.invokeOnCancellation { cancelar.cancel() }
                try {
                    gestor.getCurrentLocation(proveedor, cancelar, ContextCompat.getMainExecutor(contexto), Consumer { terminar(it) })
                } catch (_: SecurityException) {
                    terminar(null)
                }
            } else {
                val oyente = object : LocationListener {
                    override fun onLocationChanged(ubicacion: Location) = terminar(ubicacion)
                }
                continuacion.invokeOnCancellation {
                    try {
                        gestor.removeUpdates(oyente)
                    } catch (_: SecurityException) {
                        // El permiso pudo revocarse mientras se esperaba la respuesta.
                    }
                }
                try {
                    gestor.requestSingleUpdate(proveedor, oyente, Looper.getMainLooper())
                } catch (_: SecurityException) {
                    terminar(null)
                }
            }
        }
    }
}
