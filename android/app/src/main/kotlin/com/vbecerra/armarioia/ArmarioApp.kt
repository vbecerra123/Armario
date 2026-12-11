package com.vbecerra.armarioia

import android.app.Application
import com.vbecerra.armarioia.avisos.Avisos
import com.vbecerra.armarioia.datos.Contenedor
import com.vbecerra.armarioia.datos.EstadoSesion
import com.vbecerra.armarioia.datos.ReglasAviso
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Crea una sola vez las piezas compartidas de la app (cliente de Supabase, repositorios). */
class ArmarioApp : Application() {
    val contenedor: Contenedor by lazy { Contenedor(this) }

    /** Trabajo de fondo de la app mientras el proceso vive (no depende de ninguna pantalla). */
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        Avisos.crearCanal(this)

        // Avisos: se reprograman al abrir la app y cada vez que cambian en Ajustes.
        val p = contenedor.preferencias
        alcance.launch {
            combine(p.avisoManana, p.horaAviso, p.avisoNoche, p.avisoLavanderia) { manana, hora, noche, lavanderia ->
                listOf(manana, hora, noche, lavanderia)
            }
                .distinctUntilChanged()
                .collect { (manana, hora, noche, lavanderia) ->
                    Avisos.programar(this@ArmarioApp, manana as Boolean, ReglasAviso.leerHora(hora as String), noche as Boolean, lavanderia as Boolean)
                }
        }

        // Al entrar o salir de la cuenta, el widget cambia (tu día, o "Entra a Armario IA").
        alcance.launch {
            contenedor.sesion.estado
                .filter { it != EstadoSesion.Cargando }
                .map { it is EstadoSesion.Dentro }
                .distinctUntilChanged()
                .drop(1) // el primer valor es la sesión que ya había al abrir: el widget ya la conoce
                .collect { Avisos.actualizarWidget(this@ArmarioApp) }
        }
    }
}
