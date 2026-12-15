package com.vbecerra.armarioia.navegacion

import androidx.annotation.DrawableRes
import androidx.navigation3.runtime.NavKey
import com.vbecerra.armarioia.R
import kotlinx.serialization.Serializable

// Destinos de la app. Las pestañas siguen el orden de SECCIONES en Armario/docs/app.js,
// salvo el Asistente, que en la app se abre desde un botón arriba.
@Serializable data object Hoy : NavKey

/** [dia]: el día que se abre (AAAA-MM-DD), como ?dia= en docs/calendario.html. */
@Serializable data class Calendario(val dia: String? = null) : NavKey

/**
 * Armar mi pinta / Mis pintas. Desde el calendario llega el día (y el evento) para el que se arma,
 * o [elegirPara] para escoger una pinta guardada para ese día. [pestana]: 0 = Armar, 1 = Mis pintas.
 */
@Serializable data class Armar(
    val fecha: String? = null,
    val momento: String? = null,
    val evento: String? = null,
    val plan: String? = null,
    val elegirPara: String? = null,
    val pestana: Int = 0,
) : NavKey

@Serializable data object MiArmario : NavKey
@Serializable data object Ajustes : NavKey
@Serializable data object Historial : NavKey

// Fases 12 a 18
@Serializable data object Estadisticas : NavKey
@Serializable data object MeLoCompro : NavKey
@Serializable data object Deseos : NavKey
@Serializable data object Viajes : NavKey
@Serializable data class ViajeDetalle(val viajeId: String) : NavKey
@Serializable data object Retos : NavKey
@Serializable data object Soltar : NavKey

/** [pregunta]: queda escrita para que la persona la revise y la envíe (nunca se envía sola). */
@Serializable data class Asistente(val pregunta: String? = null) : NavKey

/** Formulario de prenda: `prendaId` null = agregar una nueva. Ocupa toda la pantalla (sin pestañas). */
@Serializable data class EditarPrenda(val prendaId: String? = null) : NavKey

/**
 * "Más": junta en un solo lugar lo que antes estaba repartido entre chips de Mi armario y el fondo
 * de Ajustes (Estadísticas, ¿Me lo compro?, Deseos, Soltar, Historial, Viajes, Retos). Se abre desde
 * el mismo ícono en la barra de arriba, en cualquier pantalla.
 */
@Serializable data object Mas : NavKey

/** Pestañas de la barra inferior. */
enum class Seccion(val destino: NavKey, val nombre: String, @param:DrawableRes val icono: Int) {
    HOY(Hoy, "Hoy", R.drawable.ic_hoy),
    CALENDARIO(Calendario(), "Calendario", R.drawable.ic_calendario),
    ARMAR(Armar(), "Armar", R.drawable.ic_armar),
    ARMARIO(MiArmario, "Armario", R.drawable.ic_armario),
    AJUSTES(Ajustes, "Ajustes", R.drawable.ic_ajustes),
}

object Navegacion {
    /**
     * Pila al ir a una pestaña: Hoy siempre queda en la base, así "atrás" desde otra pestaña vuelve a Hoy
     * y "atrás" desde Hoy cierra la app. [destino] permite abrir la pestaña con datos (un día, una fecha).
     */
    fun pilaPara(seccion: Seccion, destino: NavKey = seccion.destino): List<NavKey> =
        if (seccion == Seccion.HOY) listOf(Hoy) else listOf(Hoy, destino)

    /** La pestaña que se marca: la del destino de pestaña más reciente en la pila (sin importar sus datos). */
    fun seccionActual(pila: List<NavKey>): Seccion =
        pila.asReversed().firstNotNullOfOrNull { destino -> seccionDe(destino) } ?: Seccion.HOY

    // Historial ya no cuelga de Ajustes (ahora se abre desde "Más", en cualquier pestaña): marca la pestaña de abajo.
    fun seccionDe(destino: NavKey): Seccion? = when (destino) {
        is Calendario -> Seccion.CALENDARIO
        is Armar -> Seccion.ARMAR
        else -> Seccion.entries.firstOrNull { it.destino == destino }
    }
}
