package com.vbecerra.armarioia.datos

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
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
    private val modoVistaClave = stringPreferencesKey("modo_vista")
    private val temaClave = stringPreferencesKey("tema")
    private val paletaClave = stringPreferencesKey("paleta_fondo")

    /** "Ver cómo se ve": el último modo elegido (como `armario-vista-modo` en la web). */
    val modoVista: Flow<String> = contexto.almacen.data.map { it[modoVistaClave] ?: "maniqui" }
    suspend fun cambiarModoVista(modo: String) { contexto.almacen.edit { it[modoVistaClave] = modo } }

    private val detalleClave = stringPreferencesKey("detalle_asistente")

    /** Asistente: respuestas "breve" (cortas, por defecto) o "detallada". */
    val detalle: Flow<String> = contexto.almacen.data.map { it[detalleClave] ?: "breve" }
    suspend fun cambiarDetalle(v: String) { contexto.almacen.edit { it[detalleClave] = v } }

    /** Apariencia: "sistema", "claro" u "oscuro". */
    val tema: Flow<String> = contexto.almacen.data.map { it[temaClave] ?: "sistema" }
    suspend fun cambiarTema(tema: String) { contexto.almacen.edit { it[temaClave] = tema } }

    /** Paleta de fondos y acentos (se mantiene separada del modo claro/oscuro). */
    val paleta: Flow<String> = contexto.almacen.data.map { it[paletaClave] ?: "lino" }
    suspend fun cambiarPaleta(paleta: String) { contexto.almacen.edit { it[paletaClave] = paleta } }

    private val googleUsuarioClave = stringPreferencesKey("google_calendar_usuario")

    /**
     * Cuenta de Armario que conectó Google Calendar en este teléfono. La reconexión automática solo se hace
     * para esa cuenta: si otra persona entra en el mismo teléfono, no ve los eventos de la anterior.
     */
    val googleCalendarUsuario: Flow<String?> = contexto.almacen.data.map { it[googleUsuarioClave] }
    suspend fun cambiarGoogleCalendarUsuario(usuarioId: String?) {
        contexto.almacen.edit { if (usuarioId == null) it.remove(googleUsuarioClave) else it[googleUsuarioClave] = usuarioId }
    }

    private val avisoMananaClave = booleanPreferencesKey("aviso_manana")
    private val horaAvisoClave = stringPreferencesKey("hora_aviso")
    private val avisoNocheClave = booleanPreferencesKey("aviso_noche")

    /** "Aviso de la mañana": apagado por defecto (la persona lo activa en Ajustes › Avisos). */
    val avisoManana: Flow<Boolean> = contexto.almacen.data.map { it[avisoMananaClave] ?: false }
    suspend fun cambiarAvisoManana(v: Boolean) { contexto.almacen.edit { it[avisoMananaClave] = v } }

    /** Hora del aviso de la mañana, "HH:mm" (6:30 por defecto). */
    val horaAviso: Flow<String> = contexto.almacen.data.map { it[horaAvisoClave] ?: "06:30" }
    suspend fun cambiarHoraAviso(v: String) { contexto.almacen.edit { it[horaAvisoClave] = v } }

    /** "Recordarme planear mañana" (8 p. m., solo si no hay nada planeado): apagado por defecto. */
    val avisoNoche: Flow<Boolean> = contexto.almacen.data.map { it[avisoNocheClave] ?: false }
    suspend fun cambiarAvisoNoche(v: Boolean) { contexto.almacen.edit { it[avisoNocheClave] = v } }

    private val olvidadasClave = stringSetPreferencesKey("olvidadas_pospuestas")
    private val avisoLavanderiaClave = booleanPreferencesKey("aviso_lavanderia")

    /** Fase 14: "Recordarme la lavandería" (sábados 10 a. m.): apagado por defecto. */
    val avisoLavanderia: Flow<Boolean> = contexto.almacen.data.map { it[avisoLavanderiaClave] ?: false }
    suspend fun cambiarAvisoLavanderia(v: Boolean) { contexto.almacen.edit { it[avisoLavanderiaClave] = v } }

    /** Fase 12: prendas olvidadas con "Ahora no" en Hoy → hasta qué día no se vuelven a ofrecer ("id|AAAA-MM-DD"). */
    val olvidadasPospuestas: Flow<Map<String, String>> = contexto.almacen.data.map { p ->
        p[olvidadasClave].orEmpty().mapNotNull { it.split('|').takeIf { x -> x.size == 2 }?.let { (id, hasta) -> id to hasta } }.toMap()
    }
    suspend fun posponerOlvidada(id: String, hasta: String, hoy: String) {
        contexto.almacen.edit { p ->
            // De paso se limpian las que ya vencieron.
            val vigentes = p[olvidadasClave].orEmpty().filter { it.substringAfter('|') >= hoy && !it.startsWith("$id|") }
            p[olvidadasClave] = (vigentes + "$id|$hasta").toSet()
        }
    }

    /** Quitar el fondo localmente al elegir una foto: activado por defecto. */
    override val autoMejorar: Flow<Boolean> = contexto.almacen.data.map { it[autoMejorarClave] ?: true }

    override suspend fun cambiarAutoMejorar(valor: Boolean) {
        contexto.almacen.edit { it[autoMejorarClave] = valor }
    }
}
