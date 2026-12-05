import { Image } from 'expo-image'
import { router, useLocalSearchParams } from 'expo-router'
import { useEffect, useRef, useState } from 'react'
import { Alert, Pressable, StyleSheet, Switch, Text, TextInput, View } from 'react-native'

import { Boton, Chip, estilos as ui, Mensaje, Pantalla, Tarjeta, Texto } from '@/components/ui'
import { CALIDEZ, COLORES, ESTADOS, ESTAMPADOS, FORMALIDAD, GRUPOS } from '@/constants/colores'
import { Espacio, useTema } from '@/constants/theme'
import { analizarPrenda, borrarFotos, elegirFoto, plancharPrenda, subirFoto, type Sugerencia } from '@/lib/fotos'
import { useSesion } from '@/lib/sesion'
import { firmarFotos, supabase, traducir } from '@/lib/supabase'

type Categoria = { id: number; nombre: string; grupo: string }
type Ocasion = { id: number; nombre: string }

export default function Prenda() {
  const t = useTema()
  const { session } = useSesion()
  const { id } = useLocalSearchParams<{ id?: string }>()
  const editando = !!id

  const [categorias, setCategorias] = useState<Categoria[]>([])
  const [ocasiones, setOcasiones] = useState<Ocasion[]>([])
  const [nombre, setNombre] = useState('')
  const [categoriaId, setCategoriaId] = useState<number | null>(null)
  const [colores, setColores] = useState<string[]>([])
  const [otroColor, setOtroColor] = useState('')
  const [estampado, setEstampado] = useState('liso')
  const [formalidad, setFormalidad] = useState(2)
  const [calidez, setCalidez] = useState(3)
  const [lluvia, setLluvia] = useState(false)
  const [favorita, setFavorita] = useState(false)
  const [elegidas, setElegidas] = useState<number[]>([])
  const [estado, setEstado] = useState('disponible')
  const [notas, setNotas] = useState('')
  const [fotoActual, setFotoActual] = useState<{ ruta: string; url?: string } | null>(null)
  const [fotoNueva, setFotoNueva] = useState<string | null>(null)
  const [fotoOriginal, setFotoOriginal] = useState<string | null>(null) // la foto elegida, sin ningún ajuste
  const [analizando, setAnalizando] = useState(false)
  const [estadoIA, setEstadoIA] = useState<{ texto: string; ok?: boolean } | null>(null)
  const turnoIA = useRef(0) // para ignorar respuestas de una foto anterior
  const [planchando, setPlanchando] = useState(false)
  const [estadoPlancha, setEstadoPlancha] = useState<string | null>(null)
  const turnoPlancha = useRef(0)
  const [msg, setMsg] = useState('')
  const [guardando, setGuardando] = useState(false)
  const [cargando, setCargando] = useState(true)

  useEffect(() => {
    let vivo = true
    ;(async () => {
      const [cats, ocs, prenda] = await Promise.all([
        supabase.from('categorias').select('id, nombre, grupo').order('orden'),
        supabase.from('ocasiones').select('id, nombre').order('orden'),
        id ? supabase.from('v_prendas').select('*').eq('id', id).single() : Promise.resolve(null),
      ])
      if (!vivo) return
      if (cats.error) { setMsg(traducir(cats.error.message)); setCargando(false); return }
      setCategorias(cats.data); setOcasiones(ocs.data ?? [])
      const p = prenda?.data
      if (p) {
        setNombre(p.nombre); setCategoriaId(p.categoria_id); setColores(p.colores ?? []); setEstampado(p.estampado)
        setFormalidad(p.formalidad); setCalidez(p.calidez); setLluvia(p.apta_lluvia); setFavorita(p.favorita)
        setEstado(p.estado); setNotas(p.notas ?? '')
        const nombresOc: string[] = p.ocasiones ?? []
        setElegidas((ocs.data ?? []).filter((o) => nombresOc.includes(o.nombre)).map((o) => o.id))
        if (p.foto_path) {
          const urls = await firmarFotos([p.foto_path])
          if (vivo) setFotoActual({ ruta: p.foto_path, url: urls[p.foto_path] })
        }
      } else if (prenda?.error) setMsg(traducir(prenda.error.message))
      setCargando(false)
    })()
    return () => { vivo = false }
  }, [id])

  async function foto(origen: 'camara' | 'galeria') {
    try {
      const elegida = await elegirFoto(origen)
      if (elegida) {
        turnoPlancha.current++; setPlanchando(false); setEstadoPlancha(null)
        setFotoOriginal(elegida.original); setFotoNueva(elegida.mejorada); setMsg('')
        if (!editando) rellenarConIA(elegida.original) // prenda nueva: sugerir los datos de una vez
      }
    } catch (e) {
      setMsg((e as Error).message)
    }
  }

  async function rellenarConIA(fuente = fotoOriginal ?? fotoNueva ?? fotoActual?.url) {
    if (!fuente) return
    const turno = ++turnoIA.current
    setAnalizando(true); setEstadoIA({ texto: 'Mirando la prenda…' })
    try {
      const s = await analizarPrenda(fuente)
      if (turno !== turnoIA.current) return
      aplicarSugerencia(s)
      setEstadoIA({ texto: `✨ La IA llenó los datos${s.confianza < 0.6 ? ' (no está muy segura)' : ''}: ${s.categoria} · ${s.colores.join(', ')} · ${s.estampado}. Revísalos abajo antes de guardar.`, ok: true })
    } catch (e) {
      if (turno === turnoIA.current) setEstadoIA({ texto: (e as Error).message })
    } finally {
      if (turno === turnoIA.current) setAnalizando(false)
    }
  }

  /** "Planchar con IA": deja la prenda sin arrugas y bien presentada; "Usar original" la deshace. */
  async function planchar() {
    const fuente = fotoOriginal ?? fotoActual?.url
    if (!fuente) return
    const turno = ++turnoPlancha.current
    setPlanchando(true); setEstadoPlancha('👔 Planchando la prenda con IA… (puede tardar hasta un minuto)')
    try {
      const planchada = await plancharPrenda(fuente)
      if (turno !== turnoPlancha.current) return
      setFotoNueva(planchada)
      setEstadoPlancha('👔 Lista. Revisa que sea tu misma prenda (colores, logos, estampado) antes de guardar.')
    } catch (e) {
      if (turno === turnoPlancha.current) setEstadoPlancha((e as Error).message)
    } finally {
      if (turno === turnoPlancha.current) setPlanchando(false)
    }
  }

  function aplicarSugerencia(s: Sugerencia) {
    setNombre((actual) => actual.trim() ? actual : s.nombre_sugerido)
    setCategoriaId(s.categoria_id); setColores(s.colores); setEstampado(s.estampado)
    setFormalidad(s.formalidad); setCalidez(s.calidez); setLluvia(s.apta_lluvia)
    setElegidas(s.ocasiones.map((o) => o.id))
  }

  function alternarColor(c: string) {
    setColores(colores.includes(c) ? colores.filter((x) => x !== c) : [...colores, c])
  }

  function agregarOtroColor() {
    const c = otroColor.trim().toLowerCase()
    if (c && !colores.includes(c)) setColores([...colores, c])
    setOtroColor('')
  }

  async function guardar() {
    if (!session) return
    if (planchando) return setMsg('Espera a que termine de planchar la foto.')
    if (!nombre.trim()) return setMsg('Ponle un nombre a la prenda.')
    if (!categoriaId) return setMsg('Elige el tipo de prenda.')
    if (!colores.length) return setMsg('Marca al menos un color.')
    setGuardando(true); setMsg('')
    let prendaId = id ?? null
    try {
      const datos = {
        nombre: nombre.trim(), categoria_id: categoriaId, colores, estampado, formalidad, calidez,
        apta_lluvia: lluvia, favorita, notas: notas.trim() || null, ...(editando ? { estado } : {}),
      }
      if (editando) {
        const { error } = await supabase.from('prendas').update(datos).eq('id', id)
        if (error) throw error
        const { error: eb } = await supabase.from('prenda_ocasiones').delete().eq('prenda_id', id)
        if (eb) throw eb
      } else {
        const { data, error } = await supabase.from('prendas').insert(datos).select('id').single()
        if (error) throw error
        prendaId = data.id
      }
      if (elegidas.length) {
        const { error } = await supabase.from('prenda_ocasiones').insert(elegidas.map((ocasion_id) => ({ prenda_id: prendaId, ocasion_id })))
        if (error) throw error
      }
      if (fotoNueva && prendaId) {
        try {
          const ruta = await subirFoto(fotoNueva, session.user.id, prendaId)
          const { error } = await supabase.from('prendas').update({ foto_path: ruta }).eq('id', prendaId)
          if (error) { await borrarFotos([ruta]); throw error }
          await borrarFotos([fotoActual?.ruta]) // la foto anterior ya no se usa
        } catch (e) {
          // La prenda quedó guardada; solo falló la foto.
          setMsg(`Guardé la prenda, pero no la foto: ${traducir((e as Error).message)}`)
          if (!editando) router.setParams({ id: prendaId })
          return
        }
      }
      router.back()
    } catch (e) {
      setMsg(traducir((e as Error).message))
    } finally {
      setGuardando(false)
    }
  }

  function eliminar() {
    Alert.alert(`¿Eliminar "${nombre}"?`, 'Esto no se puede deshacer. Si solo ya no la usas, mejor cambia su estado a "Archivada".', [
      { text: 'Cancelar', style: 'cancel' },
      {
        text: 'Eliminar', style: 'destructive', onPress: async () => {
          const { error } = await supabase.from('prendas').delete().eq('id', id)
          if (error) return setMsg(traducir(error.message))
          await borrarFotos([fotoActual?.ruta])
          router.back()
        },
      },
    ])
  }

  const vista = fotoNueva ?? fotoActual?.url
  const campo = [estilos.campo, { color: t.texto, backgroundColor: t.fondo, borderColor: t.borde }]
  const etiqueta = [ui.etiqueta, { color: t.suave }]

  return (
    <Pantalla>
      <View style={estilos.cabecera}>
        <Text style={[ui.titulo, { color: t.texto, fontSize: 26 }]}>{editando ? 'Editar prenda' : 'Agregar prenda'}</Text>
        <Pressable accessibilityRole="button" accessibilityLabel="Cerrar" onPress={() => router.back()} hitSlop={12}>
          <Text style={{ color: t.suave, fontSize: 28 }}>×</Text>
        </Pressable>
      </View>

      {cargando ? <Texto suave>Cargando…</Texto> : (
        <>
          <Tarjeta>
            {vista ? (
              <Image source={vista} contentFit="contain" style={[estilos.foto, { backgroundColor: t.fondo2 }]} accessibilityLabel="Foto de la prenda" />
            ) : (
              <View style={[estilos.foto, estilos.sinFoto, { borderColor: t.borde }]}><Texto suave>Sin foto</Texto></View>
            )}
            {fotoNueva && fotoNueva !== fotoOriginal && (
              <Boton texto="↺ Usar original" variante="secundario" alPresionar={() => setFotoNueva(fotoOriginal)} style={{ marginTop: Espacio.dos }} />
            )}
            {vista && (
              <Boton texto="👔 Planchar con IA" variante="secundario" alPresionar={planchar} cargando={planchando}
                style={{ marginTop: Espacio.dos }} />
            )}
            {estadoPlancha && <Texto suave>{estadoPlancha}</Texto>}
            {vista && (
              <Boton texto="🪄 Llenar datos con IA" variante="secundario" alPresionar={() => rellenarConIA()} cargando={analizando}
                style={{ marginTop: Espacio.dos }} />
            )}
            {estadoIA && <Text style={{ color: estadoIA.ok ? t.ok : t.suave, marginTop: Espacio.uno }}>{estadoIA.texto}</Text>}
            <View style={estilos.fila2}>
              <Boton texto="📷 Tomar foto" variante="secundario" alPresionar={() => foto('camara')} style={{ flex: 1 }} />
              <Boton texto="🖼️ Galería" variante="secundario" alPresionar={() => foto('galeria')} style={{ flex: 1 }} />
            </View>
          </Tarjeta>

          <Tarjeta>
            <Text style={etiqueta}>Nombre</Text>
            <TextInput value={nombre} onChangeText={setNombre} maxLength={120} placeholder="Ej. Jean azul clásico…" placeholderTextColor={t.suave}
              style={campo} accessibilityLabel="Nombre" />

            <Text style={[etiqueta, { marginTop: Espacio.cuatro }]}>Tipo de prenda</Text>
            {GRUPOS.map(([g, titulo]) => {
              const delGrupo = categorias.filter((c) => c.grupo === g)
              if (!delGrupo.length) return null
              return (
                <View key={g} style={{ marginBottom: Espacio.dos }}>
                  <Text style={{ color: t.suave, fontSize: 12, marginBottom: 4 }}>{titulo}</Text>
                  <View style={ui.fila}>{delGrupo.map((c) => <Chip key={c.id} texto={c.nombre} activo={categoriaId === c.id} alPresionar={() => setCategoriaId(c.id)} />)}</View>
                </View>
              )
            })}
          </Tarjeta>

          <Tarjeta>
            <Text style={etiqueta}>Colores <Text style={{ fontWeight: '400' }}>(el primero que marques es el principal)</Text></Text>
            <View style={ui.fila}>
              {[...Object.keys(COLORES), ...colores.filter((c) => !COLORES[c])].map((c) => {
                const orden = colores.indexOf(c)
                return (
                  <Pressable key={c} accessibilityRole="button" accessibilityState={{ selected: orden >= 0 }} onPress={() => alternarColor(c)}
                    style={[estilos.color, { borderColor: orden >= 0 ? t.acento : t.borde, backgroundColor: orden >= 0 ? t.fondo2 : t.tarjeta }]}>
                    <View style={[estilos.punto, { backgroundColor: COLORES[c] ?? t.suave }]} />
                    <Text style={{ color: t.texto, fontWeight: '600', fontSize: 13 }}>{c}{orden === 0 ? ' · principal' : ''}</Text>
                  </Pressable>
                )
              })}
            </View>
            <TextInput value={otroColor} onChangeText={setOtroColor} onSubmitEditing={agregarOtroColor} returnKeyType="done"
              placeholder="Otro color (escríbelo y pulsa Enter)…" placeholderTextColor={t.suave} style={[campo, { marginTop: Espacio.tres }]}
              accessibilityLabel="Otro color" />

            <Text style={[etiqueta, { marginTop: Espacio.cuatro }]}>Estampado</Text>
            <View style={ui.fila}>{ESTAMPADOS.map((e) => <Chip key={e} texto={e} activo={estampado === e} alPresionar={() => setEstampado(e)} />)}</View>
          </Tarjeta>

          <Tarjeta>
            <Text style={etiqueta}>Formalidad: <Text style={{ color: t.texto }}>{FORMALIDAD[formalidad - 1]}</Text></Text>
            <Escala valor={formalidad} alCambiar={setFormalidad} />
            <Text style={[etiqueta, { marginTop: Espacio.cuatro }]}>Abriga: <Text style={{ color: t.texto }}>{CALIDEZ[calidez - 1]}</Text></Text>
            <Escala valor={calidez} alCambiar={setCalidez} />
            <View style={estilos.interruptor}><Texto>Sirve para lluvia</Texto><Switch value={lluvia} onValueChange={setLluvia} trackColor={{ true: t.acento }} /></View>
            <View style={estilos.interruptor}><Texto>Favorita</Texto><Switch value={favorita} onValueChange={setFavorita} trackColor={{ true: t.acento }} /></View>
          </Tarjeta>

          <Tarjeta>
            <Text style={etiqueta}>¿Para qué ocasiones?</Text>
            <View style={ui.fila}>
              {ocasiones.map((o) => (
                <Chip key={o.id} texto={o.nombre} activo={elegidas.includes(o.id)}
                  alPresionar={() => setElegidas(elegidas.includes(o.id) ? elegidas.filter((x) => x !== o.id) : [...elegidas, o.id])} />
              ))}
            </View>
            {editando && (
              <>
                <Text style={[etiqueta, { marginTop: Espacio.cuatro }]}>Estado</Text>
                <View style={ui.fila}>{ESTADOS.map(([v, n]) => <Chip key={v} texto={n} activo={estado === v} alPresionar={() => setEstado(v)} />)}</View>
              </>
            )}
            <Text style={[etiqueta, { marginTop: Espacio.cuatro }]}>Notas</Text>
            <TextInput value={notas} onChangeText={setNotas} maxLength={300} placeholder="Opcional…" placeholderTextColor={t.suave} style={campo} accessibilityLabel="Notas" />
          </Tarjeta>

          <Mensaje texto={msg} />
          <Boton texto={guardando ? 'Guardando…' : 'Guardar'} alPresionar={guardar} cargando={guardando} />
          {editando && <Boton texto="Eliminar prenda" variante="peligro" alPresionar={eliminar} style={{ marginTop: Espacio.tres }} />}
        </>
      )}
    </Pantalla>
  )
}

/** Selector de 1 a 5. */
function Escala({ valor, alCambiar }: { valor: number; alCambiar: (v: number) => void }) {
  const t = useTema()
  return (
    <View style={[estilos.escala, { backgroundColor: t.fondo }]}>
      {[1, 2, 3, 4, 5].map((n) => (
        <Pressable key={n} accessibilityRole="button" accessibilityLabel={String(n)} accessibilityState={{ selected: valor === n }}
          onPress={() => alCambiar(n)} style={[estilos.paso, valor === n && { backgroundColor: t.acento }]}>
          <Text style={{ color: valor === n ? '#fff' : t.suave, fontWeight: '700' }}>{n}</Text>
        </Pressable>
      ))}
    </View>
  )
}

const estilos = StyleSheet.create({
  cabecera: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', marginBottom: Espacio.cuatro },
  foto: { width: '100%', height: 280, borderRadius: 16 },
  sinFoto: { alignItems: 'center', justifyContent: 'center', borderWidth: 2, borderStyle: 'dashed', height: 160 },
  fila2: { flexDirection: 'row', gap: Espacio.dos, marginTop: Espacio.tres },
  campo: { borderWidth: 1.5, borderRadius: 14, paddingHorizontal: 14, paddingVertical: 12, fontSize: 16 },
  color: { flexDirection: 'row', alignItems: 'center', gap: 6, paddingVertical: 7, paddingHorizontal: 12, borderRadius: 999, borderWidth: 1.5 },
  punto: { width: 16, height: 16, borderRadius: 8, borderWidth: 1, borderColor: 'rgba(0,0,0,0.2)' },
  escala: { flexDirection: 'row', borderRadius: 14, padding: 4, gap: 4 },
  paso: { flex: 1, alignItems: 'center', paddingVertical: 10, borderRadius: 11 },
  interruptor: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', marginTop: Espacio.cuatro },
})
