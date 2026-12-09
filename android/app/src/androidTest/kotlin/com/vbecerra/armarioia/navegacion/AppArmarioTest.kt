package com.vbecerra.armarioia.navegacion

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vbecerra.armarioia.ui.theme.ArmarioIATheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppArmarioTest {

    @get:Rule val reglaCompose = createComposeRule()

    @Test
    fun cambiaDePestanaYAbreElAsistente() {
        reglaCompose.setContent { ArmarioIATheme { AppArmario() } }

        reglaCompose.onNodeWithText("¿Cómo va tu día?").assertIsDisplayed()
        reglaCompose.onNodeWithText("Armario").performClick()
        reglaCompose.onNodeWithText("Mi armario").assertIsDisplayed()
        reglaCompose.onNodeWithContentDescription("Asistente").performClick()
        reglaCompose.onNodeWithText("¿En qué te ayudo? Pregúntame por tu ropa, el clima o qué ponerte.").assertIsDisplayed()
    }
}
