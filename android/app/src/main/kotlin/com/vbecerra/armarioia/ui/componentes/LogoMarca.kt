package com.vbecerra.armarioia.ui.componentes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vbecerra.armarioia.ui.theme.ArmarioIATheme
import com.vbecerra.armarioia.ui.theme.Degradado

/** Logo de la cabecera de la web: cuadro con degradado y "A", más "Armario IA". */
@Composable
fun LogoMarca(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(36.dp).background(Degradado, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text("A", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
        }
        Text(
            buildAnnotatedString {
                append("Armario ")
                withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) { append("IA") }
            },
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LogoMarcaPreview() {
    ArmarioIATheme { LogoMarca() }
}
