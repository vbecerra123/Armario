package com.vbecerra.armarioia.ui.login

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vbecerra.armarioia.ui.theme.ArmarioIATheme

@Composable
fun PantallaLogin(vm: LoginViewModel = viewModel(factory = LoginViewModel.Fabrica)) {
    val estado by vm.estado.collectAsStateWithLifecycle()
    ContenidoLogin(
        estado = estado,
        onModo = vm::cambiarModo,
        onApodo = vm::cambiarApodo,
        onCorreo = vm::cambiarCorreo,
        onContrasena = vm::cambiarContrasena,
        onEnviar = vm::enviar,
    )
}

@Composable
fun ContenidoLogin(
    estado: EstadoLogin,
    onModo: (ModoLogin) -> Unit,
    onApodo: (String) -> Unit,
    onCorreo: (String) -> Unit,
    onContrasena: (String) -> Unit,
    onEnviar: () -> Unit,
) {
    val foco = LocalFocusManager.current
    val enviar = { foco.clearFocus(); onEnviar() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Cabecera()
            Spacer(Modifier.height(18.dp))

            // Tarjeta como `main` de la web: máx. 420 px, borde suave y radio 28.
            Column(
                Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.extraLarge)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.extraLarge)
                    .padding(horizontal = 22.dp, vertical = 26.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    if (estado.modo == ModoLogin.REGISTRO) "Un espacio para tu estilo." else "Qué bueno tenerte aquí.",
                    style = MaterialTheme.typography.titleLarge,
                )
                Pestanas(estado.modo, onModo)

                if (estado.modo == ModoLogin.REGISTRO) {
                    Campo(
                        etiqueta = "Apodo",
                        valor = estado.apodo,
                        onCambio = onApodo,
                        placeholder = "¿Cómo te llamamos?",
                        teclado = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                    )
                }
                Campo(
                    etiqueta = "Correo",
                    valor = estado.correo,
                    onCambio = onCorreo,
                    teclado = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        autoCorrectEnabled = false,
                        imeAction = if (estado.modo == ModoLogin.RECUPERAR) ImeAction.Send else ImeAction.Next,
                    ),
                    acciones = KeyboardActions(onSend = { enviar() }),
                )
                if (estado.modo != ModoLogin.RECUPERAR) {
                    CampoContrasena(estado.contrasena, onContrasena, onEnviar = enviar)
                }

                estado.aviso?.let { aviso ->
                    Text(
                        // Con ícono, no solo con color: el rojo y el morado se confunden con daltonismo.
                        (if (aviso.esError) "⚠️ " else "✓ ") + aviso.texto,
                        color = if (aviso.esError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }

                BotonPrincipal(estado.textoBoton, cargando = estado.enviando, onClick = enviar)

                TextButton(
                    onClick = { onModo(ModoLogin.RECUPERAR) },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) { Text("Olvidé mi contraseña") }
            }
        }
    }
}

/** `.marca-hero` de docs/index.html. */
@Composable
private fun Cabecera() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(64.dp).background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium),
            contentAlignment = Alignment.Center,
        ) {
            Text("A", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 28.sp)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            buildAnnotatedString {
                append("Armario ")
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append("IA") }
            },
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Tu armario, tus planes y una forma más sencilla de vestirte.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** `.tabs` de la web: Entrar / Crear cuenta. En "recuperar" ninguna queda marcada. */
@Composable
private fun Pestanas(modo: ModoLogin, onModo: (ModoLogin) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(ModoLogin.ENTRAR to "Entrar", ModoLogin.REGISTRO to "Crear cuenta").forEach { (m, texto) ->
            val activa = m == modo
            Box(
                Modifier
                    .weight(1f)
                    .background(
                        if (activa) MaterialTheme.colorScheme.surfaceContainerLowest else Color.Transparent,
                        RoundedCornerShape(12.dp),
                    )
                    .clickable { onModo(m) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    texto,
                    fontWeight = FontWeight.Bold,
                    color = if (activa) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Campo(
    etiqueta: String,
    valor: String,
    onCambio: (String) -> Unit,
    placeholder: String? = null,
    teclado: KeyboardOptions = KeyboardOptions.Default,
    acciones: KeyboardActions = KeyboardActions.Default,
    transformacion: VisualTransformation = VisualTransformation.None,
    final: @Composable (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = valor,
        onValueChange = onCambio,
        label = { Text(etiqueta) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = teclado,
        keyboardActions = acciones,
        visualTransformation = transformacion,
        trailingIcon = final,
        shape = MaterialTheme.shapes.small,
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CampoContrasena(valor: String, onCambio: (String) -> Unit, onEnviar: () -> Unit) {
    var visible by rememberSaveable { mutableStateOf(false) }
    Campo(
        etiqueta = "Contraseña",
        valor = valor,
        onCambio = onCambio,
        teclado = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        acciones = KeyboardActions(onDone = { onEnviar() }),
        transformacion = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        final = {
            TextButton(onClick = { visible = !visible }) { Text(if (visible) "Ocultar" else "Ver") }
        },
    )
}

/** `button.primario` de la web: degradado de la marca. */
@Composable
private fun BotonPrincipal(texto: String, cargando: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = !cargando,
        shape = MaterialTheme.shapes.small,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f),
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        contentPadding = ButtonDefaults.ContentPadding,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .alpha(if (cargando) 0.7f else 1f)
    ) {
        if (cargando) {
            CircularProgressIndicator(Modifier.size(22.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.5.dp)
        } else {
            Text(texto, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

@Preview(name = "Entrar", showSystemUi = true)
@Preview(name = "Entrar · oscuro", showSystemUi = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LoginPreview() {
    ArmarioIATheme {
        ContenidoLogin(
            estado = EstadoLogin(correo = "ana@correo.com", aviso = Aviso("Correo o contraseña incorrectos.", true)),
            onModo = {}, onApodo = {}, onCorreo = {}, onContrasena = {}, onEnviar = {},
        )
    }
}

@Preview(name = "Crear cuenta", showSystemUi = true)
@Composable
private fun RegistroPreview() {
    ArmarioIATheme {
        ContenidoLogin(
            estado = EstadoLogin(modo = ModoLogin.REGISTRO),
            onModo = {}, onApodo = {}, onCorreo = {}, onContrasena = {}, onEnviar = {},
        )
    }
}
