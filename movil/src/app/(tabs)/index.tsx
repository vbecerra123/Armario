import { useCallback, useState } from 'react'
import { router, useFocusEffect } from 'expo-router'
import { StyleSheet, Switch, Text, TextInput, View } from 'react-native'

import { FotosOutfit } from '@/components/fotos-outfit'
import { Boton, Chip, estilos as ui, Mensaje, Pantalla, Tarjeta, TarjetaDegradado, Texto, Titulo } from '@/components/ui'
import { Espacio, useTema } from '@/constants/theme'
import { geocodificar, pronostico, type Clima } from '@/lib/clima'
import { generarCombinaciones, type Candidato, type Prenda } from '@/lib/motor'
import { useSesion } from '@/lib/sesion'
import { firmarFotos, hoyBogota, supabase, traducir } from '@/lib/supabase'

const ANIMOS = ['Con energía', 'Tranqui', 'Cansado/a', 'Quiero verme elegante', 'Quiero ir cómodo/a', 'Con frío']
// plan → ocasión del catálogo + formalidad sugerida (igual que en la web)
const PLANES: Record<string, [string, number]> = {
  'Universidad': ['universidad', 2], 'Oficina': ['oficina', 4], 'Reunión formal': ['reunión formal', 4], 'Día normal': ['diario', 2],
  'Cita': ['cita', 3], 'Fiesta': ['fiesta', 4], 'Casa': ['casa', 1], 'Deporte': ['deporte', 1],
}

type Perfil = { apodo: string; ciudad: string; lat: number; lon: number; colores_evitar: string[]; onboarding_listo: boolean }

export default function Hoy() {
  const t = useTema()
  const { session } = useSesion()
  const hoy = hoyBogota()
  const [perfil, setPerfil] = useState<Perfil | null>(null)
  const [clima, setClima] = useState<Clima | null>(null)
  const [errorClima, setErrorClima] = useState('')
  const [animo, setAnimo] = useState<string | null>(null)
  const [plan, setPlan] = useState<string | null>(null)
  const [noche, setNoche] = useState(false)
  const [viajo, setViajo] = useState(false)
  const [ciudad, setCiudad] = useState('')
  const [diaId, setDiaId] = useState<string | null>(null)
  const [candidatos, setCandidatos] = useState<Candidato[] | null>(null)
  const [ocultos, setOcultos] = useState<Set<number>>(new Set())
  const [aceptado, setAceptado] = useState<number | null>(null)
  const [urls, setUrls] = useState<Record<string, string>>({})
  const [msg, setMsg] = useState('')
  const [cargando, setCargando] = useState(false)
  const [refrescando, setRefrescando] = useState(false)

  const cargarClima = useCallback(async (p: Perfil, otraCiudad?: string) => {
    setErrorClima('')
    try {
      if (otraCiudad) {
        const g = await geocodificar(otraCiudad)
        if (!g) throw new Error(`No encontré "${otraCiudad}"`)
        setClima(await pronostico(g.lat, g.lon, g.nombre, hoy))
      } else setClima(await pronostico(p.lat, p.lon, p.ciudad, hoy))
    } catch (e) {
      setClima(null); setErrorClima((e as Error).message)
    }
  }, [hoy])

  const cargar = useCallback(async () => {
    if (!session) return
    const [p, d] = await Promise.all([
      supabase.from('perfiles').select('apodo, ciudad, lat, lon, colores_evitar, onboarding_listo').eq('id', session.user.id).single(),
      supabase.from('dias').select('*').eq('fecha', hoy).maybeSingle(),
    ])
    if (p.error) return setMsg(traducir(p.error.message))
    setPerfil(p.data)
    if (d.data) {
      setDiaId(d.data.id); setAnimo(d.data.animo); setPlan(d.data.planes); setNoche(!!d.data.sale_de_noche)
      if (d.data.ciudad_destino) { setViajo(true); setCiudad(d.data.ciudad_destino) }
    }
    await cargarClima(p.data, d.data?.ciudad_destino ?? undefined)
  }, [session, hoy, cargarClima])

  // Recarga cada vez que se abre la pestaña (por ejemplo, después de cambiar algo en otra)
  useFocusEffect(useCallback(() => { cargar() }, [cargar]))

  async function sugerir() {
    if (!session || !perfil) return
    if (!plan) return setMsg('Cuéntame qué vas a hacer hoy para elegir bien.')
    setCargando(true); setMsg(''); setAceptado(null)
    try {
      const destino = viajo ? ciudad.trim() || null : null
      const { data: dia, error } = await supabase.from('dias')
        .upsert({ usuario_id: session.user.id, fecha: hoy, animo, planes: plan, sale_de_noche: noche, ciudad_destino: destino, clima }, { onConflict: 'usuario_id,fecha' })
        .select().single()
      if (error) throw error
      setDiaId(dia.id)

      const r = await supabase.from('v_prendas').select('*').neq('estado', 'archivada')
      if (r.error) throw r.error
      const armario = r.data as Prenda[]

      const [ocasion, base] = PLANES[plan]
      let formalidad = base
      if (animo === 'Quiero verme elegante') formalidad = Math.min(5, formalidad + 1)
      if (animo === 'Quiero ir cómodo/a' || animo === 'Cansado/a') formalidad = Math.max(1, formalidad - 1)
      const franjas = (clima?.franjas ?? []).filter((f) => noche || f.franja !== 'noche')
      let temperatura = franjas.length ? Math.min(...franjas.map((f) => f.temp_min)) : undefined
      if (animo === 'Con frío' && temperatura !== undefined) temperatura -= 3
      const probLluvia = franjas.length ? Math.max(...franjas.map((f) => f.lluvia_prob)) : 0

      const c = generarCombinaciones(armario, { ocasion, formalidad, temperatura, probLluvia, coloresEvitar: perfil.colores_evitar ?? [], cantidad: 9 })
      setUrls(await firmarFotos(c.flatMap((x) => x.prendas.map((p) => p.foto_path))))
      setCandidatos(c); setOcultos(new Set())
      if (!armario.length) setMsg('Tu armario está vacío. Agrega prendas en la pestaña Armario.')
    } catch (e) {
      setMsg(traducir((e as Error).message))
    } finally {
      setCargando(false)
    }
  }

  async function ponerme(c: Candidato, i: number) {
    if (!diaId) return
    try {
      const o = await supabase.from('outfits').insert({ origen: 'ia', nombre: plan ?? '' }).select('id').single()
      if (o.error) throw o.error
      const capa = (g: string) => (['abrigo', 'calzado', 'accesorio'].includes(g) ? g : 'base')
      let r = await supabase.from('outfit_prendas').insert(c.prendas.map((p) => ({ outfit_id: o.data.id, prenda_id: p.id, capa: capa(p.grupo) })))
      if (r.error) throw r.error
      r = await supabase.from('sugerencias').insert({ outfit_id: o.data.id, dia_id: diaId, puntaje: c.puntaje, explicacion: c.razones.join(', '), estado: 'aceptada' })
      if (r.error) throw r.error
      r = await supabase.from('usos').insert({ outfit_id: o.data.id, dia_id: diaId, fecha: hoy })
      if (r.error) throw r.error
      setAceptado(i)
    } catch (e) {
      setMsg(traducir((e as Error).message))
    }
  }

  const visibles = (candidatos ?? []).map((c, i) => ({ c, i })).filter(({ i }) => !ocultos.has(i)).slice(0, 3)
  const fecha = new Date().toLocaleDateString('es-CO', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'America/Bogota' })
  const lluvia = clima ? Math.max(...clima.franjas.map((f) => f.lluvia_prob)) : 0

  return (
    <Pantalla alRefrescar={async () => { setRefrescando(true); await cargar(); setRefrescando(false) }} refrescando={refrescando}>
      <Titulo sub={fecha.charAt(0).toUpperCase() + fecha.slice(1)}>Hola, {perfil?.apodo || 'tú'}</Titulo>

      {perfil && !perfil.onboarding_listo && (
        <Tarjeta>
          <Text style={[ui.subtitulo, { color: t.texto }]}>👋 Bienvenido/a a Armario IA</Text>
          <Texto suave style={{ marginBottom: Espacio.tres }}>
            Cuéntame tu ciudad, tu estilo y los colores que te gustan para que las sugerencias sean más tuyas. Después agrega tu ropa en Armario.
          </Texto>
          <Boton texto="Completar mi perfil" alPresionar={() => router.navigate('/ajustes')} />
        </Tarjeta>
      )}

      <TarjetaDegradado>
        {clima ? (
          <>
            <View style={estilos.climaCab}>
              <Text style={estilos.blanco}>Clima en {clima.ciudad.split(',')[0]}</Text>
              <Text style={[estilos.blanco, estilos.rango]}>{clima.temp_min}° – {clima.temp_max}°</Text>
            </View>
            <View style={estilos.franjas}>
              {clima.franjas.map((f) => (
                <View key={f.franja} style={estilos.franja}>
                  <Text style={[estilos.blanco, { fontSize: 12, textTransform: 'capitalize' }]}>{f.franja}</Text>
                  <Text style={{ fontSize: 24 }}>{f.lluvia_prob >= 60 ? '🌧️' : f.lluvia_prob >= 30 ? '🌦️' : '⛅'}</Text>
                  <Text style={[estilos.blanco, { fontWeight: '700', fontVariant: ['tabular-nums'] }]}>{f.temp_min}°–{f.temp_max}°</Text>
                  <Text style={[estilos.blanco, { fontSize: 12, opacity: 0.9 }]}>lluvia {f.lluvia_prob}%</Text>
                </View>
              ))}
            </View>
            <Text style={[estilos.blanco, { marginTop: Espacio.tres, opacity: 0.95 }]}>
              {lluvia >= 60 ? 'Lleva algo para la lluvia: zapatos cerrados y una chaqueta que aguante agua.'
                : clima.temp_min < 12 ? 'Hace frío temprano y en la noche: piensa en capas.' : 'Buen día para ir ligero, con una capa por si acaso.'}
            </Text>
          </>
        ) : (
          <Text style={estilos.blanco}>{errorClima ? `No pude consultar el clima (${errorClima}). Igual puedo sugerirte outfits.` : 'Consultando el clima…'}</Text>
        )}
      </TarjetaDegradado>

      <Tarjeta>
        <Text style={[ui.subtitulo, { color: t.texto }]}>¿Cómo va tu día?</Text>
        <Text style={[ui.etiqueta, { color: t.suave }]}>¿Cómo te sientes?</Text>
        <View style={ui.fila}>{ANIMOS.map((a) => <Chip key={a} texto={a} activo={animo === a} alPresionar={() => setAnimo(animo === a ? null : a)} />)}</View>
        <Text style={[ui.etiqueta, { color: t.suave, marginTop: Espacio.cuatro }]}>¿Qué vas a hacer?</Text>
        <View style={ui.fila}>{Object.keys(PLANES).map((p) => <Chip key={p} texto={p} activo={plan === p} alPresionar={() => { setPlan(plan === p ? null : p); setMsg('') }} />)}</View>
        <View style={estilos.interruptor}><Texto>Salgo de noche</Texto><Switch value={noche} onValueChange={setNoche} trackColor={{ true: t.acento }} /></View>
        <View style={estilos.interruptor}><Texto>Hoy estoy en otra ciudad</Texto><Switch value={viajo} onValueChange={setViajo} trackColor={{ true: t.acento }} /></View>
        {viajo && (
          <TextInput value={ciudad} onChangeText={setCiudad} placeholder="Ej. Medellín…" placeholderTextColor={t.suave} accessibilityLabel="Ciudad"
            onEndEditing={() => perfil && cargarClima(perfil, ciudad.trim() || undefined)}
            style={[estilos.campo, { color: t.texto, backgroundColor: t.fondo, borderColor: t.borde }]} />
        )}
        <Mensaje texto={msg} />
        <Boton texto={cargando ? 'Pensando…' : 'Sugerirme outfits'} alPresionar={sugerir} cargando={cargando} style={{ marginTop: Espacio.dos }} />
      </Tarjeta>

      {candidatos && (
        visibles.length ? (
          <>
            <Text style={[ui.subtitulo, { color: t.texto }]}>Te propongo</Text>
            {visibles.map(({ c, i }) => (
              <Tarjeta key={i}>
                <FotosOutfit prendas={c.prendas} urls={urls} />
                <Texto style={{ marginTop: Espacio.tres }}>
                  {c.razones.length ? `Por qué funciona: ${c.razones.join(', ')}.` : 'Combinación equilibrada para tu día.'}
                </Texto>
                {aceptado === i ? (
                  <>
                    <Mensaje tipo="ok" texto="¡Listo! Lo guardé en tu historial. Que te vaya bien hoy." />
                    <Boton texto="Ver mi historial" variante="secundario" alPresionar={() => router.push('/historial')} />
                  </>
                ) : (
                  <View style={[estilos.acciones]}>
                    <Boton texto="Me lo pongo" alPresionar={() => ponerme(c, i)} style={{ flex: 1 }} />
                    <Boton texto="Otra opción" variante="secundario" alPresionar={() => setOcultos(new Set([...ocultos, i]))} style={{ flex: 1 }} />
                  </View>
                )}
              </Tarjeta>
            ))}
          </>
        ) : (
          <Tarjeta>
            <Texto>No encontré combinaciones completas. Necesito al menos una prenda de arriba y una de abajo (o un vestido) y un calzado.</Texto>
          </Tarjeta>
        )
      )}
    </Pantalla>
  )
}

const estilos = StyleSheet.create({
  blanco: { color: '#fff', fontSize: 15 },
  climaCab: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'baseline', marginBottom: Espacio.tres },
  rango: { fontSize: 26, fontWeight: '800', fontVariant: ['tabular-nums'] },
  franjas: { flexDirection: 'row', gap: Espacio.dos },
  franja: { flex: 1, alignItems: 'center', gap: 2, padding: Espacio.dos, borderRadius: 14, backgroundColor: 'rgba(255,255,255,0.18)' },
  interruptor: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', marginTop: Espacio.tres },
  campo: { borderWidth: 1.5, borderRadius: 14, paddingHorizontal: 14, paddingVertical: 12, fontSize: 16, marginTop: Espacio.tres },
  acciones: { flexDirection: 'row', gap: Espacio.dos, marginTop: Espacio.tres },
})
