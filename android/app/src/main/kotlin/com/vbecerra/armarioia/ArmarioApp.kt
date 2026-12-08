package com.vbecerra.armarioia

import android.app.Application
import com.vbecerra.armarioia.datos.Contenedor

/** Crea una sola vez las piezas compartidas de la app (cliente de Supabase, repositorios). */
class ArmarioApp : Application() {
    val contenedor: Contenedor by lazy { Contenedor(this) }
}
