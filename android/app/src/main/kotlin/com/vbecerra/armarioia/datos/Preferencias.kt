package com.vbecerra.armarioia.datos

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.almacen: DataStore<Preferences> by preferencesDataStore(name = "preferencias")

/** Preferencias de este teléfono (como `armario-foto` en el localStorage de la web). */
interface PreferenciasFoto {
    val autoMejorar: Flow<Boolean>
    suspend fun cambiarAutoMejorar(valor: Boolean)
}

class Preferencias(private val contexto: Context) : PreferenciasFoto {
    private val autoMejorarClave = booleanPreferencesKey("auto_mejorar_foto")

    /** "Mejorar foto automáticamente": activada por defecto. */
    override val autoMejorar: Flow<Boolean> = contexto.almacen.data.map { it[autoMejorarClave] ?: true }

    override suspend fun cambiarAutoMejorar(valor: Boolean) {
        contexto.almacen.edit { it[autoMejorarClave] = valor }
    }
}
