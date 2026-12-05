import { useCallback, useState } from 'react'
import { router, useFocusEffect } from 'expo-router'
import { Alert, Linking, StyleSheet, Text, TextInput, View } from 'react-native'

import { Boton, Chip, estilos as ui, Mensaje, Pantalla, Tarjeta, TarjetaDegradado, Texto, Titulo } from '@/components/ui'
import { COLORES as PALETA } from '@/constants/colores'
import { Espacio, useTema } from '@/constants/theme'
import { geocodificar } from '@/lib/clima'
import { useSesion } from '@/lib/sesion'
import { supabase, traducir, URL_MCP, URL_WEB } from '@/lib/supabase'

const COLORES = Object.keys(PALETA)

type Perfil = { apodo: string; ciudad: string; estilo: string; colores_favoritos: string[]; colores_evitar: string[] }

export default function Ajustes() {
  const t = useTema()
  const { session } = useSesion()
  const [perfil, setPerfil] = useState<Perfil | null>(null)
  const [apodo, setApodo] = useState('')
  const [ciudad, setCiudad] = useState('')
  const [estilo, setEstilo] = useState('')
  const [favoritos, setFavoritos] = useState<string[]>([])
  const [evitar, setEvitar] = useState<string[]>([])
  const [msg, setMsg] = useState<{ texto: string; tipo: 'error' | 'ok' }>({ texto: '', tipo: 'ok' })
  const [guardando, setGuardando] = useState(false)

  const cargar = useCallback(async () => {
    if (!session) return
    const { data, error } = await supabase.from('perfiles').select('apodo, ciudad, estilo, colores_favoritos, colores_evitar').eq('id', session.user.id).single()
    if (error) return setMsg({ texto: traducir(error.message), tipo: 'error' })
    setPerfil(data); setApodo(data.apodo); setCiudad(data.ciudad); setEstilo(data.estilo)
    setFavoritos(data.colores_favoritos); setEvitar(data.colores_evitar)
  }, [session])

  // Recarga cada vez que se abre la pestaña (por ejemplo, después de cambiar algo en otra)
  useFocusEffect(useCallback(() => { cargar() }, [cargar]))

  async function guardar() {
    if (!session || !perfil) return
    setGuardando(true); setMsg({ texto: '', tipo: 'ok' })
    try {
      const cambios: Record<string, unknown> = { apodo: apodo.trim(), estilo: estilo.trim(), colores_favoritos: favoritos, colores_evitar: evitar, onboarding_listo: true }
      if (ciudad.trim() && ciudad.trim() !== perfil.ciudad) {
        const g = await geocodificar(ciudad.trim())
        if (!g) throw new Error(`No encontré la ciudad "${ciudad.trim()}". Prueba con otro nombre.`)
        Object.assign(cambios, { ciudad: g.nombre, lat: g.lat, lon: g.lon })
      }
      const { data, error } = await supabase.from('perfiles').update(cambios).eq('id', session.user.id).select('apodo, ciudad, estilo, colores_favoritos, colores_evitar').single()
      if (error) throw error
      setPerfil(data); setCiudad(data.ciudad)
      setMsg({ texto: 'Guardado.', tipo: 'ok' })
    } catch (e) {
      setMsg({ texto: traducir((e as Error).message), tipo: 'error' })
    } finally {
      setGuardando(false)
    }
  }

  /** Un color no puede estar en las dos listas. */
  function alternar(color: string, lista: string[], set: (v: string[]) => void, otra: string[], setOtra: (v: string[]) => void) {
    if (lista.includes(color)) set(lista.filter((c) => c !== color))
    else { set([...lista, color]); setOtra(otra.filter((c) => c !== color)) }
  }

  /** Borra la cuenta, las fotos y todos los datos (función eliminar-cuenta). Pide confirmar dos veces. */
  function eliminarCuenta() {
    const borrar = async () => {
      const { error } = await supabase.functions.invoke('eliminar-cuenta', { body: { confirmar: 'ELIMINAR' } })
      if (error) {
        const cuerpo = await (error as { context?: Response }).context?.json?.().catch(() => null)
        return Alert.alert('No se pudo eliminar', cuerpo?.error ?? 'Intenta de nuevo.')
      }
      await supabase.auth.signOut({ scope: 'local' }).catch(() => {})
      Alert.alert('Cuenta eliminada', 'Tu cuenta y todos tus datos fueron eliminados.')
    }
    Alert.alert('Eliminar mi cuenta', 'Se borrarán para siempre tu cuenta, tus prendas, fotos, outfits e historial. No se puede deshacer.', [
      { text: 'Cancelar', style: 'cancel' },
      {
        text: 'Continuar', style: 'destructive', onPress: () => Alert.alert('¿Estás seguro?', 'Esta es la última confirmación.', [
          { text: 'Cancelar', style: 'cancel' },
          { text: 'Eliminar para siempre', style: 'destructive', onPress: borrar },
        ]),
      },
    ])
  }

  function salir() {
    Alert.alert('Cerrar sesión', '¿Seguro que quieres salir?', [
      { text: 'Cancelar', style: 'cancel' },
      { text: 'Salir', style: 'destructive', onPress: () => supabase.auth.signOut() },
    ])
  }

  const campo = [estilos.campo, { color: t.texto, backgroundColor: t.fondo, borderColor: t.borde }]
  const nombre = perfil?.apodo || session?.user.email?.split('@')[0] || ''

  return (
    <Pantalla>
      <Titulo sub="Tu perfil, tus colores y tu cuenta.">Ajustes</Titulo>

      <TarjetaDegradado style={estilos.hero}>
        <View style={estilos.avatar}><Text style={estilos.avatarLetra}>{nombre.charAt(0).toUpperCase() || '·'}</Text></View>
        <View style={{ flex: 1 }}>
          <Text style={estilos.heroNombre}>{nombre}</Text>
          <Text style={estilos.heroSub} numberOfLines={1}>{session?.user.email} · {perfil?.ciudad}</Text>
        </View>
      </TarjetaDegradado>

      <Tarjeta>
        <Text style={[ui.subtitulo, { color: t.texto }]}>Perfil</Text>
        <Text style={[ui.etiqueta, { color: t.suave }]}>Apodo</Text>
        <TextInput value={apodo} onChangeText={setApodo} maxLength={40} autoComplete="nickname" style={campo} accessibilityLabel="Apodo" />
        <Text style={[ui.etiqueta, { color: t.suave }]}>Ciudad (para el clima)</Text>
        <TextInput value={ciudad} onChangeText={setCiudad} placeholder="Ej. Bogotá…" placeholderTextColor={t.suave} style={campo} accessibilityLabel="Ciudad" />
        <Text style={[ui.etiqueta, { color: t.suave }]}>Tu estilo (el asistente lo tiene en cuenta)</Text>
        <TextInput value={estilo} onChangeText={setEstilo} multiline maxLength={400} placeholder="Ej. Casual y cómodo entre semana…"
          placeholderTextColor={t.suave} style={[campo, { minHeight: 84, textAlignVertical: 'top' }]} accessibilityLabel="Tu estilo" />

        <Text style={[ui.etiqueta, { color: t.suave, marginTop: Espacio.cuatro }]}>Colores que me encantan</Text>
        <View style={ui.fila}>{COLORES.map((c) => <Chip key={c} texto={c} activo={favoritos.includes(c)} alPresionar={() => alternar(c, favoritos, setFavoritos, evitar, setEvitar)} />)}</View>
        <Text style={[ui.etiqueta, { color: t.suave, marginTop: Espacio.cuatro }]}>Prefiero evitarlos</Text>
        <View style={ui.fila}>{COLORES.map((c) => <Chip key={c} texto={c} activo={evitar.includes(c)} alPresionar={() => alternar(c, evitar, setEvitar, favoritos, setFavoritos)} />)}</View>

        <Mensaje texto={msg.texto} tipo={msg.tipo} />
        <Boton texto="Guardar" alPresionar={guardar} cargando={guardando} style={{ marginTop: Espacio.tres }} />
      </Tarjeta>

      <Tarjeta>
        <Text style={[ui.subtitulo, { color: t.texto }]}>Conectar con Claude</Text>
        <Texto suave>Agrega este conector en claude.ai › Configuración › Conectores. Entra con esta misma cuenta.</Texto>
        <Text selectable style={[estilos.url, { color: t.texto, backgroundColor: t.fondo, borderColor: t.borde }]}>{URL_MCP}</Text>
        <Boton texto="Abrir la web de Armario IA" variante="secundario" alPresionar={() => Linking.openURL(URL_WEB)} />
      </Tarjeta>

      <Tarjeta>
        <Text style={[ui.subtitulo, { color: t.texto }]}>Tu historial</Text>
        <Texto suave style={{ marginBottom: Espacio.tres }}>Los outfits que te has puesto, día por día.</Texto>
        <Boton texto="Ver lo que me he puesto" variante="secundario" alPresionar={() => router.push('/historial')} />
      </Tarjeta>

      <Tarjeta>
        <Text style={[ui.subtitulo, { color: t.texto }]}>Cuenta</Text>
        <Texto suave style={{ marginBottom: Espacio.tres }}>{session?.user.email}</Texto>
        <Boton texto="Cerrar sesión" variante="peligro" alPresionar={salir} />
        <Boton texto="Eliminar mi cuenta" variante="secundario" alPresionar={eliminarCuenta} style={{ marginTop: Espacio.dos }} />
      </Tarjeta>
    </Pantalla>
  )
}

const estilos = StyleSheet.create({
  campo: { borderWidth: 1.5, borderRadius: 14, paddingHorizontal: 14, paddingVertical: 12, fontSize: 16 },
  hero: { flexDirection: 'row', alignItems: 'center', gap: Espacio.cuatro },
  avatar: { width: 60, height: 60, borderRadius: 20, backgroundColor: 'rgba(255,255,255,0.22)', borderWidth: 2, borderColor: 'rgba(255,255,255,0.45)', alignItems: 'center', justifyContent: 'center' },
  avatarLetra: { color: '#fff', fontSize: 26, fontWeight: '800' },
  heroNombre: { color: '#fff', fontSize: 22, fontWeight: '800' },
  heroSub: { color: 'rgba(255,255,255,0.88)', fontSize: 14 },
  url: { fontFamily: 'monospace', fontSize: 12, borderWidth: 1, borderStyle: 'dashed', borderRadius: 12, padding: Espacio.tres, marginVertical: Espacio.tres },
})
