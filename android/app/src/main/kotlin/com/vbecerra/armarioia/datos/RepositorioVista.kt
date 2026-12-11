package com.vbecerra.armarioia.datos

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlin.math.ceil
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Una prenda de la pinta, como la necesita "Ver cómo se ve". */
data class PiezaPinta(val grupo: String, val nombre: String, val colores: List<String>, val fotoPath: String?)

/** Collage de docs/lib/vista.js: 500×500, en orden de lectura (abrigo, arriba, abajo, zapatos, accesorios). */
object Collage {
    const val LADO = 500
    const val MARGEN = 6
    /** MODOS_VISTA en docs/lib/vista.js. */
    val MODOS = listOf("maniqui" to "En maniquí", "mujer" to "Puesta · mujer", "hombre" to "Puesta · hombre", "junta" to "Juntas")
    private val ORDEN = mapOf("abrigo" to 0, "superior" to 1, "completo" to 1, "inferior" to 2, "calzado" to 3, "accesorio" to 4)

    fun ordenar(piezas: List<PiezaPinta>) = piezas.sortedBy { ORDEN[it.grupo] ?: 9 }

    /** Columnas y filas según cuántas fotos hay (1 → 1×1, 2-4 → 2 columnas, 5+ → 3 columnas). */
    fun cuadricula(n: Int): Pair<Int, Int> {
        val cols = if (n <= 1) 1 else if (n <= 4) 2 else 3
        return cols to ceil(n / cols.toDouble()).toInt()
    }
}

/** "Ver cómo se ve junta": arma el collage, llama a `vestir-pinta`, sube la imagen y la deja en outfits.vista_path. */
class RepositorioVista(
    private val supabase: SupabaseClient,
    private val funciones: ClienteIA,
) {
    /** Genera la imagen y devuelve (ruta, url firmada de 1 hora). */
    suspend fun generar(outfitId: String, piezas: List<PiezaPinta>, urls: Map<String, String>, modo: String): Pair<String, String> {
        val usuarioId = supabase.auth.currentUserOrNull()?.id ?: throw ErrorArmario("Tu sesión venció. Vuelve a entrar.")
        val orden = Collage.ordenar(piezas)

        // fotos (las que se puedan bajar)
        val imagenes = coroutineScope {
            orden.map { p ->
                async {
                    val url = p.fotoPath?.let { urls[it] } ?: return@async null
                    runCatching {
                        val bytes = funciones.descargar(url)
                        withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                    }.getOrNull()
                }
            }.awaitAll()
        }
        val conFoto = orden.zip(imagenes).filter { it.second != null }.map { it.first to it.second!! }
        if (conFoto.isEmpty()) throw ErrorArmario("Ninguna prenda de esta pinta tiene foto. Agrega fotos en tu armario.")

        val collage = withContext(Dispatchers.Default) { dibujarCollage(conFoto.map { it.second }) }
        val listaPiezas = buildJsonArray {
            conFoto.forEach { (p, _) -> add(pieza(p, true)) }
            orden.filter { p -> conFoto.none { it.first === p } }.forEach { add(pieza(it, false)) }
        }
        val r = funciones.llamar(
            "vestir-pinta",
            buildJsonObject {
                put("imagen", "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(collage))
                put("modo", modo)
                put("piezas", listaPiezas)
            },
            sinRed = "No pude conectarme con la IA.",
            falla = "La IA no pudo armar la imagen.",
        )
        val imagen = r["imagen"]?.jsonPrimitive?.content ?: throw ErrorIA("La IA no pudo armar la imagen.")
        val mime = r["mime"]?.jsonPrimitive?.content ?: "image/jpeg"
        val bytes = Base64.getDecoder().decode(imagen)

        val ruta = "$usuarioId/pintas/$outfitId.jpg"
        supabase.storage.from(BUCKET).upload(ruta, bytes) {
            upsert = true
            contentType = ContentType.parse(mime)
        }
        supabase.from("outfits").update(buildJsonObject { put("vista_path", ruta) }) { filter { eq("id", outfitId) } }
        val url = supabase.storage.from(BUCKET).createSignedUrl(ruta, 1.hours)
        return ruta to url
    }

    /**
     * Fase 15: la imagen para compartir. La de "Ver cómo se ve" si existe; si no, el collage de las fotos.
     * Abajo, el nombre de la pinta y una marca pequeña "Armario IA" (sin correo ni apodo de la persona).
     */
    suspend fun imagenParaCompartir(piezas: List<PiezaPinta>, urls: Map<String, String>, vistaUrl: String?, titulo: String): ByteArray {
        val base: Bitmap = vistaUrl?.let { u ->
            runCatching { funciones.descargar(u) }.getOrNull()?.let { b -> withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(b, 0, b.size) } }
        } ?: run {
            val orden = Collage.ordenar(piezas)
            val fotos = coroutineScope {
                orden.map { p ->
                    async {
                        val url = p.fotoPath?.let { urls[it] } ?: return@async null
                        runCatching { funciones.descargar(url) }.getOrNull()
                            ?.let { withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(it, 0, it.size) } }
                    }
                }.awaitAll().filterNotNull()
            }
            if (fotos.isEmpty()) throw ErrorArmario("Ninguna prenda de esta pinta tiene foto. Agrega fotos en tu armario.")
            val jpeg = withContext(Dispatchers.Default) { dibujarCollage(fotos) }
            BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        }
        return withContext(Dispatchers.Default) { conPie(base, titulo) }
    }

    private fun conPie(img: Bitmap, titulo: String): ByteArray {
        val ancho = 1000
        val alto = (img.height * ancho / img.width.toFloat()).toInt()
        val pie = 110
        val lienzo = Bitmap.createBitmap(ancho, alto + pie, Bitmap.Config.ARGB_8888)
        val c = Canvas(lienzo)
        c.drawColor(android.graphics.Color.rgb(0xF6, 0xF4, 0xED))
        c.drawBitmap(img, null, RectF(0f, 0f, ancho.toFloat(), alto.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        img.recycle()
        val texto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(0x29, 0x2D, 0x26); textSize = 40f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
        }
        val marca = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(0x5C, 0x6B, 0x4F); textSize = 28f; textAlign = Paint.Align.RIGHT }
        val nombre = titulo.ifBlank { "Mi pinta" }.let { if (it.length > 38) it.take(37) + "…" else it }
        c.drawText(nombre, 36f, alto + pie / 2f + 14f, texto)
        c.drawText("Armario IA", ancho - 36f, alto + pie / 2f + 10f, marca)
        return ByteArrayOutputStream().use { s ->
            lienzo.compress(Bitmap.CompressFormat.JPEG, 90, s)
            lienzo.recycle()
            s.toByteArray()
        }
    }

    private fun pieza(p: PiezaPinta, enCollage: Boolean) = buildJsonObject {
        put("rol", p.grupo); put("nombre", p.nombre)
        put("colores", JsonArray(p.colores.map { JsonPrimitive(it) })); put("en_collage", enCollage)
    }

    /** armarCollage() de docs/lib/vista.js: fondo blanco, cada foto centrada en su celda con 6 px de margen. JPEG 88. */
    private fun dibujarCollage(fotos: List<Bitmap>): ByteArray {
        val lado = Collage.LADO
        val (cols, filas) = Collage.cuadricula(fotos.size)
        val lienzo = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888)
        val c = Canvas(lienzo)
        c.drawColor(android.graphics.Color.WHITE)
        val ancho = lado.toFloat() / cols; val alto = lado.toFloat() / filas; val m = Collage.MARGEN
        val pintura = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        fotos.forEachIndexed { i, img ->
            val x = (i % cols) * ancho; val y = (i / cols) * alto
            val escala = minOf((ancho - m * 2) / img.width, (alto - m * 2) / img.height)
            val w = img.width * escala; val h = img.height * escala
            c.drawBitmap(img, null, RectF(x + (ancho - w) / 2, y + (alto - h) / 2, x + (ancho - w) / 2 + w, y + (alto - h) / 2 + h), pintura)
            img.recycle()
        }
        return ByteArrayOutputStream().use { s ->
            lienzo.compress(Bitmap.CompressFormat.JPEG, 88, s)
            lienzo.recycle()
            s.toByteArray()
        }
    }
}
