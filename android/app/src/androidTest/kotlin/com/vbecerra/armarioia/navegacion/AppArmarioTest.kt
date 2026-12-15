package com.vbecerra.armarioia.navegacion

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vbecerra.armarioia.ui.theme.ArmarioIATheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppArmarioTest {

    @get:Rule val reglaCompose = createComposeRule()

    // Se conceden de antemano: el diálogo del sistema para pedirlos taparía la pantalla y haría fallar la prueba.
    @Before
    fun concederPermisosDeEjecucion() {
        val instrumentacion = InstrumentationRegistry.getInstrumentation()
        val paquete = instrumentacion.targetContext.packageName
        listOf(
            android.Manifest.permission.POST_NOTIFICATIONS,
            android.Manifest.permission.ACCESS_COARSE_LOCATION,
            android.Manifest.permission.ACCESS_FINE_LOCATION,
        ).forEach { instrumentacion.uiAutomation.grantRuntimePermission(paquete, it) }
    }

    @Test
    fun cambiaDePestanaYAbreElAsistente() {
        reglaCompose.setContent { ArmarioIATheme { AppArmario() } }

        reglaCompose.onNodeWithText("¿Cómo va tu día?").assertIsDisplayed()
        reglaCompose.onNodeWithText("Armario").performClick()
        reglaCompose.onNodeWithText("Mi armario").assertIsDisplayed()
        reglaCompose.onNodeWithContentDescription("Asistente").performClick()
        reglaCompose.onNodeWithText("¿En qué te ayudo? Pregúntame por tu ropa, el clima o qué ponerte.").assertIsDisplayed()
    }

    @Test
    fun masJuntaLasHerramientasEscondidasYAbreCadaUna() {
        reglaCompose.setContent { ArmarioIATheme { AppArmario() } }

        // El ícono "Más" está siempre en la barra de arriba, en cualquier pestaña.
        reglaCompose.onNodeWithContentDescription("Más").performClick()
        reglaCompose.onNodeWithText("Tu armario en números").assertIsDisplayed()
        reglaCompose.onNodeWithText("¿Me lo compro?").assertIsDisplayed()
        reglaCompose.onNodeWithText("Lista de deseos").assertIsDisplayed()
        reglaCompose.onNodeWithText("¿Las sueltas?").assertIsDisplayed()
        // Fuera de la primera pantalla sin desplazar: confirma que la lista llega hasta el final.
        reglaCompose.onNodeWithText("Mi historial").performScrollTo().assertIsDisplayed()
        reglaCompose.onNodeWithText("Mis viajes y maletas").performScrollTo().assertIsDisplayed()
        reglaCompose.onNodeWithText("Mis retos y rachas").performScrollTo().assertIsDisplayed()

        reglaCompose.onNodeWithText("¿Las sueltas?").performScrollTo().performClick()
        reglaCompose.onNodeWithText("Prendas que no usas hace más de 6 meses. Liberar espacio te ayuda a vestir mejor con lo que sí usas.").assertIsDisplayed()
    }
}
