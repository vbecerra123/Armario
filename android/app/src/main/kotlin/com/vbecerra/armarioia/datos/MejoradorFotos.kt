package com.vbecerra.armarioia.datos

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Resultado de "Mejorar foto": el JPEG nuevo y, si no se pudo quitar el fondo, el aviso para la persona. */
class ResultadoMejora(val jpeg: ByteArray, val aviso: String?, val ms: Long)

/**
 * Foto de catálogo en el teléfono (igual que mejorarFoto() de docs/lib/mejorar-foto.js):
 * ML Kit separa la prenda, se corrige el color medido solo sobre ella, y se centra sobre fondo crema
 * con una sombra suave. Si ML Kit no la distingue, solo se corrige el color.
 * Nada sale del teléfono: el modelo de ML Kit llega por Google Play services.
 */
object MejoradorFotos {

    suspend fun mejorar(jpeg: ByteArray): ResultadoMejora = withContext(Dispatchers.Default) {
        val inicio = System.currentTimeMillis()
        val fuente = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: throw ErrorArmario("No pude leer esa imagen.")
        val w = fuente.width; val h = fuente.height

        var aviso: String? = null
        val mascara: IntArray? = try {
            val m = mascaraDe(fuente)
            if (m != null && FotoCatalogo.mascaraUtil(m)) m
            else { aviso = "No distinguí bien la prenda del fondo; solo mejoré la luz y el color."; null }
        } catch (e: Exception) {
            aviso = "No pude quitar el fondo en este teléfono; solo mejoré la luz y el color."
            null
        }

        val px = IntArray(w * h)
        fuente.getPixels(px, 0, w, 0, 0, w, h)
        fuente.recycle()
        FotoCatalogo.corregirColor(px, mascara)

        val caja = mascara?.let { FotoCatalogo.caja(it, w, h) }
        val final: Bitmap = if (mascara == null || caja == null) {
            Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        } else {
            // prenda recortada con transparencia
            for (i in px.indices) px[i] = (px[i] and 0x00FFFFFF) or (mascara[i] shl 24)
            val recortada = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            lienzoCatalogo(recortada, caja).also { recortada.recycle() }
        }

        val salida = ByteArrayOutputStream()
        final.compress(Bitmap.CompressFormat.JPEG, 85, salida)
        final.recycle()
        ResultadoMejora(salida.toByteArray(), aviso, System.currentTimeMillis() - inicio)
    }

    /** Máscara 0-255 a partir del alfa de la "prenda en primer plano" de ML Kit. null si no encontró nada. */
    private suspend fun mascaraDe(fuente: Bitmap): IntArray? {
        val opciones = SubjectSegmenterOptions.Builder().enableForegroundBitmap().build()
        val segmentador = SubjectSegmentation.getClient(opciones)
        try {
            val resultado = segmentador.process(InputImage.fromBitmap(fuente, 0)).esperar()
            val frente = resultado.foregroundBitmap ?: return null
            val px = IntArray(frente.width * frente.height)
            frente.getPixels(px, 0, frente.width, 0, 0, frente.width, frente.height)
            frente.recycle()
            if (frente.width != fuente.width || frente.height != fuente.height) return null
            return IntArray(px.size) { (px[it] ushr 24) and 0xFF }
        } finally {
            segmentador.close()
        }
    }

    /** Lienzo 3:4 de 1080×1440: fondo crema, sombra suave y la prenda centrada (máx. 84 %). */
    private fun lienzoCatalogo(recortada: Bitmap, caja: FotoCatalogo.Caja): Bitmap {
        val final = Bitmap.createBitmap(FotoCatalogo.ANCHO_FINAL, FotoCatalogo.ALTO_FINAL, Bitmap.Config.ARGB_8888)
        val lienzo = Canvas(final)
        lienzo.drawColor(FotoCatalogo.COLOR_FONDO)
        val u = FotoCatalogo.ubicar(caja.ancho, caja.alto)

        // Sombra elíptica difuminada bajo la prenda (sombra() en mejorar-foto.js)
        val rx = u.ancho * 0.42f
        val ry = max(10f, u.alto * 0.035f)
        lienzo.save()
        lienzo.translate(FotoCatalogo.ANCHO_FINAL / 2f, u.y + u.alto * 0.97f)
        lienzo.scale(rx, ry)
        val sombra = Paint().apply {
            shader = RadialGradient(0f, 0f, 1f, 0x1F000000, 0x00000000, Shader.TileMode.CLAMP) // rgba(0,0,0,0.12) → 0
        }
        lienzo.drawRect(-1f, -1f, 1f, 1f, sombra)
        lienzo.restore()

        val pintura = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        lienzo.drawBitmap(
            recortada,
            Rect(caja.x, caja.y, caja.x + caja.ancho, caja.y + caja.alto),
            RectF(u.x, u.y, u.x + u.ancho, u.y + u.alto),
            pintura,
        )
        return final
    }

    private suspend fun <T> Task<T>.esperar(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
        addOnCanceledListener { cont.cancel() }
    }
}
