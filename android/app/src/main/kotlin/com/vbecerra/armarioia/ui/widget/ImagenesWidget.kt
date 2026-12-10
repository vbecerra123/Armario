package com.vbecerra.armarioia.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.view.WindowManager
import java.io.File
import kotlin.math.max

// Adaptado de la skill glance-appwidget-updates-and-memory (WidgetBitmapUtils.kt).
// Android 17 limita la memoria de imágenes de un widget a ~6 × ancho × alto de la pantalla:
// las fotos se reducen al tamaño del widget antes de dárselas a Glance.

/** Estimación del tope de memoria de imágenes de un widget (6 × ancho × alto de la pantalla). */
fun topeMemoriaWidget(contexto: Context): Long {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val limites = contexto.getSystemService(WindowManager::class.java)?.currentWindowMetrics?.bounds
        if (limites != null && limites.width() > 0 && limites.height() > 0) {
            return 6L * limites.width().toLong() * limites.height().toLong()
        }
    }
    val dm = contexto.resources.displayMetrics
    return 6L * dm.widthPixels.toLong() * dm.heightPixels.toLong()
}

/** Lee [archivo] reducido a [maxAnchoDp] × [maxAltoDp] (RGB_565, 2 bytes por píxel) y dentro del tope. */
fun leerImagenWidget(
    contexto: Context,
    archivo: File,
    imagenesDistintas: Int = 1,
    maxAnchoDp: Int = 160,
    maxAltoDp: Int = 200,
    config: Bitmap.Config = Bitmap.Config.RGB_565,
): Bitmap? {
    if (!archivo.exists()) return null
    val densidad = contexto.resources.displayMetrics.density
    val anchoPx = max(1, (maxAnchoDp * densidad).toInt())
    val altoPx = max(1, (maxAltoDp * densidad).toInt())
    val bytesPedidos = when (config) {
        Bitmap.Config.ALPHA_8 -> 1L
        Bitmap.Config.RGB_565 -> 2L
        else -> 4L
    }
    val topePorImagen = topeMemoriaWidget(contexto) / max(1, imagenesDistintas)
    val medidas = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
        inPreferredConfig = config
    }
    BitmapFactory.decodeFile(archivo.absolutePath, medidas)
    if (medidas.outWidth <= 0 || medidas.outHeight <= 0) return null
    val bytesPorPixel = if (medidas.outConfig != null && medidas.outConfig != config) 4L else bytesPedidos
    var muestreo = 1
    while (
        (medidas.outWidth / (muestreo * 2) >= anchoPx && medidas.outHeight / (muestreo * 2) >= altoPx) ||
        (medidas.outWidth / muestreo > anchoPx * 2) ||
        (medidas.outHeight / muestreo > altoPx * 2)
    ) {
        muestreo *= 2
    }
    while (max(1, medidas.outWidth / muestreo).toLong() * max(1, medidas.outHeight / muestreo).toLong() * bytesPorPixel > topePorImagen) {
        muestreo *= 2
    }
    return BitmapFactory.decodeFile(
        archivo.absolutePath,
        BitmapFactory.Options().apply {
            inSampleSize = muestreo
            inPreferredConfig = config
        },
    )
}
