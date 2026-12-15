package com.vbecerra.armarioia.ui.hoy

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vbecerra.armarioia.datos.OutfitPlaneado
import com.vbecerra.armarioia.datos.PintaPlaneada
import com.vbecerra.armarioia.datos.PintaPuesta
import com.vbecerra.armarioia.datos.PrendaDeOutfit
import com.vbecerra.armarioia.datos.PrendaPinta
import com.vbecerra.armarioia.ui.theme.ArmarioIATheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Hoy muestra lo que ya te pusiste, aunque no estuviera planeado (antes solo salían las pintas planeadas). */
@RunWith(AndroidJUnit4::class)
class ContenidoHoyTest {

    @get:Rule val reglaCompose = createComposeRule()

    private fun outfit(id: String, nombre: String) = OutfitPlaneado(
        id, nombre,
        prendas = listOf(
            PrendaDeOutfit("base", PrendaPinta("$id-1", "Camisa blanca", listOf("blanco"))),
            PrendaDeOutfit("calzado", PrendaPinta("$id-2", "Tenis", listOf("negro"))),
        ),
    )

    @Test
    fun muestraLaPintaPuestaSinPlanear() {
        val estado = EstadoHoy(
            fecha = "2026-12-14", cargandoClima = false,
            puestasHoy = listOf(PintaPuesta("u1", outfit("o1", "Armada por mí"))),
        )
        reglaCompose.setContent { ArmarioIATheme { ContenidoHoy(estado, AccionesHoy()) } }

        reglaCompose.onNodeWithText("Lo que te pusiste hoy").assertIsDisplayed()
        reglaCompose.onNodeWithText("Armada por mí").assertIsDisplayed()
        reglaCompose.onNodeWithText("✓ Quedó en tu historial").assertIsDisplayed()
        reglaCompose.onNodeWithText("Ver en el calendario →").assertIsDisplayed()
    }

    @Test
    fun laPlaneadaYaPuestaQuedaMarcada() {
        val estado = EstadoHoy(
            fecha = "2026-12-14", cargandoClima = false,
            planeadas = listOf(PintaPlaneada("p1", "Reunión", outfit("o1", "Oficina"))),
            puestas = setOf("o1"),
        )
        reglaCompose.setContent { ArmarioIATheme { ContenidoHoy(estado, AccionesHoy()) } }

        reglaCompose.onNodeWithText("Tu pinta lista para hoy").assertIsDisplayed()
        reglaCompose.onNodeWithText("✓ Ya la registraste hoy").assertIsDisplayed()
    }
}
