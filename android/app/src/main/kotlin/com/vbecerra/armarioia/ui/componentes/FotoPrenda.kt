package com.vbecerra.armarioia.ui.componentes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.vbecerra.armarioia.datos.Catalogos

/**
 * Foto de una prenda desde su URL firmada. La caché usa la ruta (`foto_path`) como clave, no la URL,
 * porque la URL firmada cambia cada hora y la foto no.
 * Sin foto: el color principal de fondo y el nombre de la categoría, como la web.
 */
@Composable
fun FotoPrenda(
    fotoPath: String?,
    url: String?,
    descripcion: String,
    colorPrincipal: String?,
    categoria: String,
    modifier: Modifier = Modifier,
    escala: ContentScale = ContentScale.Crop,
) {
    if (fotoPath != null && url != null) {
        val contexto = LocalContext.current
        val pedido = remember(fotoPath, url) {
            ImageRequest.Builder(contexto)
                .data(url)
                .memoryCacheKey(fotoPath)
                .diskCacheKey(fotoPath)
                .crossfade(true)
                .build()
        }
        AsyncImage(
            model = pedido,
            contentDescription = descripcion,
            contentScale = escala,
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        )
    } else {
        Box(
            modifier.background(Catalogos.muestra(colorPrincipal) ?: MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            // el nombre del color escrito, no solo el fondo: sirve también con daltonismo
            Text(
                listOfNotNull(categoria.ifBlank { null }, colorPrincipal?.ifBlank { null }).joinToString(" · "),
                color = Color(0xFF1C1530),
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .background(Color.White.copy(alpha = 0.9f), MaterialTheme.shapes.extraLarge)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

/** Cuadro con la foto llenando el espacio (para tarjetas). */
@Composable
fun FotoPrendaLlena(fotoPath: String?, url: String?, descripcion: String, colorPrincipal: String?, categoria: String) {
    FotoPrenda(fotoPath, url, descripcion, colorPrincipal, categoria, Modifier.fillMaxSize())
}
