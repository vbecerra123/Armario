package com.vbecerra.armarioia.navegacion

import androidx.annotation.DrawableRes
import androidx.navigation3.runtime.NavKey
import com.vbecerra.armarioia.R
import kotlinx.serialization.Serializable

// Destinos de la app. Las pestañas siguen el orden de SECCIONES en Armario/docs/app.js,
// salvo el Asistente, que en la app se abre desde un botón arriba.
@Serializable data object Hoy : NavKey
@Serializable data object Calendario : NavKey
@Serializable data object Armar : NavKey
@Serializable data object MiArmario : NavKey
@Serializable data object Ajustes : NavKey
@Serializable data object Asistente : NavKey

/** Formulario de prenda: `prendaId` null = agregar una nueva. Ocupa toda la pantalla (sin pestañas). */
@Serializable data class EditarPrenda(val prendaId: String? = null) : NavKey

/** Pestañas de la barra inferior. */
enum class Seccion(val destino: NavKey, val nombre: String, @param:DrawableRes val icono: Int) {
    HOY(Hoy, "Hoy", R.drawable.ic_hoy),
    CALENDARIO(Calendario, "Calendario", R.drawable.ic_calendario),
    ARMAR(Armar, "Armar", R.drawable.ic_armar),
    ARMARIO(MiArmario, "Armario", R.drawable.ic_armario),
    AJUSTES(Ajustes, "Ajustes", R.drawable.ic_ajustes),
}

object Navegacion {
    /**
     * Pila al tocar una pestaña: Hoy siempre queda en la base, así "atrás" desde otra pestaña vuelve a Hoy
     * y "atrás" desde Hoy cierra la app.
     */
    fun pilaPara(seccion: Seccion): List<NavKey> =
        if (seccion == Seccion.HOY) listOf(Hoy) else listOf(Hoy, seccion.destino)

    /** La pestaña que se marca: la del destino de pestaña más reciente en la pila. */
    fun seccionActual(pila: List<NavKey>): Seccion =
        pila.asReversed().firstNotNullOfOrNull { destino -> Seccion.entries.firstOrNull { it.destino == destino } }
            ?: Seccion.HOY
}
