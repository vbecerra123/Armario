package com.vbecerra.armarioia.datos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Prepara las fotos de las prendas: máx. 1280 px, JPEG calidad 85, con la orientación de la cámara (EXIF). */
object ProcesadorFotos {
    const val LADO_MAX = 1280
    const val CALIDAD_JPEG = 85
    const val MAX_BYTES = 5 * 1024 * 1024 // límite del bucket `prendas`

    /** Tamaño final para que el lado más largo no pase de [ladoMax] (nunca agranda). */
    fun tamanoReducido(ancho: Int, alto: Int, ladoMax: Int = LADO_MAX): Pair<Int, Int> {
        val escala = minOf(1f, ladoMax.toFloat() / max(ancho, alto))
        return max(1, (ancho * escala).roundToInt()) to max(1, (alto * escala).roundToInt())
    }

    /** inSampleSize (potencia de 2) para decodificar sin gastar memoria, dejando al menos [ladoMax] px en el lado largo. */
    fun muestreo(ancho: Int, alto: Int, ladoMax: Int = LADO_MAX): Int {
        var m = 1
        while (max(ancho, alto) / (m * 2) >= ladoMax) m *= 2
        return m
    }

    /** Lee la foto elegida (galería o cámara) y devuelve el JPEG listo para subir. Corre fuera del hilo principal. */
    suspend fun prepararJpeg(contexto: Context, uri: Uri, ladoMax: Int = LADO_MAX): ByteArray {
        val bytes = withContext(Dispatchers.IO) {
            contexto.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } ?: throw ErrorArmario("No pude leer esa imagen.")
        return jpegReducido(bytes, ladoMax)
    }

    /** Cualquier imagen (JPEG, PNG, WebP) → JPEG de máx. [ladoMax] px, respetando la orientación EXIF. */
    suspend fun jpegReducido(bytes: ByteArray, ladoMax: Int = LADO_MAX): ByteArray = withContext(Dispatchers.Default) {
        val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, limites)
        if (limites.outWidth <= 0 || limites.outHeight <= 0) {
            throw ErrorArmario("No pude leer esa imagen. Usa una foto JPG o PNG, o tómala con \"Tomar foto\".")
        }
        val opciones = BitmapFactory.Options().apply { inSampleSize = muestreo(limites.outWidth, limites.outHeight, ladoMax) }
        val decodificada = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opciones)
            ?: throw ErrorArmario("No pude leer esa imagen.")

        val exif = runCatching { ExifInterface(bytes.inputStream()) }.getOrNull()
        val (ancho, alto) = tamanoReducido(decodificada.width, decodificada.height, ladoMax)
        val matriz = Matrix().apply {
            postScale(ancho.toFloat() / decodificada.width, alto.toFloat() / decodificada.height)
            if (exif?.isFlipped == true) postScale(-1f, 1f)
            exif?.rotationDegrees?.takeIf { it != 0 }?.let { postRotate(it.toFloat()) }
        }
        val final = Bitmap.createBitmap(decodificada, 0, 0, decodificada.width, decodificada.height, matriz, true)
        if (final !== decodificada) decodificada.recycle()

        ByteArrayOutputStream().use { salida ->
            final.compress(Bitmap.CompressFormat.JPEG, CALIDAD_JPEG, salida)
            final.recycle()
            salida.toByteArray()
        }
    }
}
