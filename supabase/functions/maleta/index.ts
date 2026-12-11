// Maleta para viajes (Fase 16). Exige sesión (withSupabase auth 'user'): todo con el token de la persona, así que RLS aplica.
//
// Entrada (POST, JSON):
//   { accion: 'crear', ciudad, desde, hasta (AAAA-MM-DD, máx. 14 días), planes?: { [fecha]: plan } | plan, lavadora?, mano? }
//       → { viaje }   (guarda viajes + viaje_prendas)
//   { accion: 'regenerar', viaje_id }  → { viaje }   (vuelve a armar con las mismas opciones; conserva lo agregado a mano)
//   { accion: 'clima', viaje_id }      → { viaje }   (actualiza el clima y los avisos, sin cambiar las prendas)
//   error: { error, codigo }
//
// Clima: el pronóstico de Open-Meteo llega hasta 7 días. Para los días más lejanos se usa el clima del mismo día del año
// pasado (Open-Meteo Historical, gratis y sin llave) y el día queda marcado como "aproximado".
import 'jsr:@supabase/functions-js/edge-runtime.d.ts'

import { withSupabase } from '@supabase/server'

import { geocodificar, pronosticoSieteDias, type Clima } from '../_shared/clima.ts'
import { capsulaMaleta, type DiaViaje } from '../_shared/maleta.ts'
import type { Prenda } from '../_shared/motor.ts'
import { PLANES } from '../_shared/planes.ts'

class ErrorPedido extends Error {
  constructor(public estado: number, public codigo: string, mensaje: string) { super(mensaje) }
}
const responder = (cuerpo: unknown, estado = 200) => Response.json(cuerpo, { status: estado })
const esFecha = (f: unknown): f is string =>
  typeof f === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(f) && !Number.isNaN(Date.parse(`${f}T12:00:00Z`))
const sumar = (f: string, n: number) => new Date(Date.parse(`${f}T12:00:00Z`) + n * 86_400_000).toISOString().slice(0, 10)
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const COLUMNAS = 'id, nombre, categoria, grupo, colores, estampado, formalidad, calidez, apta_lluvia, favorita, estado, veces_usada, ultimo_uso, foto_path, ocasiones'
const hoyBogota = () => new Date().toLocaleDateString('en-CA', { timeZone: 'America/Bogota' })

/** Clima de cada fecha: pronóstico si está entre los próximos 7 días; si no, el del mismo día del año pasado. */
async function climaDelViaje(lat: number, lon: number, ciudad: string, fechas: string[]): Promise<Map<string, { clima: Clima | null; aproximado: boolean }>> {
  const r = new Map<string, { clima: Clima | null; aproximado: boolean }>()
  const semana = await pronosticoSieteDias(lat, lon, ciudad).catch(() => [] as Clima[])
  for (const c of semana) if (fechas.includes(c.fecha)) r.set(c.fecha, { clima: c, aproximado: false })
  const faltan = fechas.filter((f) => !r.has(f))
  if (faltan.length) {
    const pasado = faltan.map((f) => `${Number(f.slice(0, 4)) - 1}${f.slice(4)}`)
    const url = `https://archive-api.open-meteo.com/v1/archive?latitude=${lat}&longitude=${lon}` +
      `&start_date=${pasado[0]}&end_date=${pasado[pasado.length - 1]}&daily=temperature_2m_max,temperature_2m_min,precipitation_sum&timezone=auto`
    try {
      const resp = await fetch(url, { signal: AbortSignal.timeout(15_000) })
      const j = resp.ok ? await resp.json() : null
      const tiempos: string[] = j?.daily?.time ?? []
      faltan.forEach((f, i) => {
        const k = tiempos.indexOf(pasado[i])
        if (k < 0) return r.set(f, { clima: null, aproximado: true })
        const min = Math.round(j.daily.temperature_2m_min[k]), max = Math.round(j.daily.temperature_2m_max[k])
        const lluvia = (j.daily.precipitation_sum[k] ?? 0) >= 1 ? 60 : 15
        r.set(f, { clima: { ciudad, fecha: f, temp_min: min, temp_max: max, lluvia_prob: lluvia,
          franjas: [{ franja: 'mañana', temp_min: min, temp_max: Math.round((min + max) / 2), lluvia_prob: lluvia },
                    { franja: 'tarde', temp_min: Math.round((min + max) / 2), temp_max: max, lluvia_prob: lluvia }] }, aproximado: true })
      })
    } catch {
      for (const f of faltan) r.set(f, { clima: null, aproximado: true })
    }
  }
  return r
}

// deno-lint-ignore no-explicit-any
type Db = any

async function armarYGuardar(supabase: Db, viaje: Record<string, any>, coloresEvitar: string[], aMano: string[]) {
  const fechas: string[] = []
  for (let f = viaje.desde; f <= viaje.hasta; f = sumar(f, 1)) fechas.push(f)
  const climas = await climaDelViaje(viaje.lat, viaje.lon, viaje.ciudad, fechas)
  const planes = viaje.opciones?.planes ?? {}
  const dias: DiaViaje[] = fechas.map((f) => ({
    fecha: f, plan: typeof planes === 'string' ? planes : planes[f] ?? 'Día normal',
    clima: climas.get(f)?.clima ?? null, aproximado: climas.get(f)?.aproximado ?? true,
  }))
  const armario = await supabase.from('v_prendas').select(COLUMNAS).eq('estado', 'disponible')
  if (armario.error) throw new ErrorPedido(500, 'armario', 'No pude leer tu armario.')
  const r = capsulaMaleta(armario.data as Prenda[], dias, { lavadora: !!viaje.opciones?.lavadora, mano: !!viaje.opciones?.mano, coloresEvitar })

  const act = await supabase.from('viajes').update({ plan: r.dias, avisos: r.avisos }).eq('id', viaje.id).select('*').single()
  if (act.error) throw new ErrorPedido(500, 'guardar', 'No pude guardar la maleta.')
  // Se conserva lo que la persona agregó a mano y lo que ya marcó como empacado.
  const previas = await supabase.from('viaje_prendas').select('prenda_id, empacada, agregada_a_mano').eq('viaje_id', viaje.id)
  const empacadas = new Set((previas.data ?? []).filter((x: any) => x.empacada).map((x: any) => x.prenda_id))
  const manuales = new Set([...aMano, ...(previas.data ?? []).filter((x: any) => x.agregada_a_mano).map((x: any) => x.prenda_id)])
  await supabase.from('viaje_prendas').delete().eq('viaje_id', viaje.id).eq('agregada_a_mano', false)
  const filas = r.prendas.filter((id) => !manuales.has(id))
    .map((id) => ({ viaje_id: viaje.id, prenda_id: id, empacada: empacadas.has(id), agregada_a_mano: false }))
  if (filas.length) {
    const ins = await supabase.from('viaje_prendas').upsert(filas, { onConflict: 'viaje_id,prenda_id' })
    if (ins.error) throw new ErrorPedido(500, 'guardar', 'No pude guardar las prendas de la maleta.')
  }
  return act.data
}

Deno.serve(withSupabase({ auth: 'user' }, async (req, { supabase, userClaims }) => {
  try {
    if (req.method !== 'POST') throw new ErrorPedido(405, 'metodo', 'Usa POST.')
    // deno-lint-ignore no-explicit-any
    let b: any
    try { b = await req.json() } catch { throw new ErrorPedido(400, 'pedido_invalido', 'El pedido no es un JSON válido.') }
    const accion = String(b?.accion ?? '')
    const perfil = await supabase.from('perfiles').select('colores_evitar').eq('id', userClaims!.id).single()
    const coloresEvitar: string[] = perfil.data?.colores_evitar ?? []

    if (accion === 'crear') {
      const ciudad = String(b.ciudad ?? '').trim().slice(0, 80)
      if (!ciudad) throw new ErrorPedido(400, 'ciudad', 'Escribe la ciudad del viaje.')
      if (!esFecha(b.desde) || !esFecha(b.hasta)) throw new ErrorPedido(400, 'fechas', 'Elige la fecha de ida y la de regreso.')
      if (b.hasta < b.desde) throw new ErrorPedido(400, 'fechas', 'El regreso no puede ser antes de la ida.')
      if (b.desde < hoyBogota()) throw new ErrorPedido(400, 'fechas', 'El viaje no puede empezar en el pasado.')
      if ((Date.parse(b.hasta) - Date.parse(b.desde)) / 86_400_000 > 13) throw new ErrorPedido(400, 'fechas', 'El viaje puede durar máximo 14 días.')
      const g = await geocodificar(ciudad)
      if (!g) throw new ErrorPedido(400, 'ciudad', `No encontré la ciudad "${ciudad}".`)
      let planes: unknown = typeof b.planes === 'string' && b.planes in PLANES ? b.planes : {}
      if (b.planes && typeof b.planes === 'object') {
        planes = Object.fromEntries(Object.entries(b.planes).filter(([f, v]) => esFecha(f) && typeof v === 'string' && v in PLANES).slice(0, 14))
      }
      const opciones = { planes, lavadora: b.lavadora === true, mano: b.mano === true }
      const ins = await supabase.from('viajes').insert({ ciudad: g.nombre, lat: g.lat, lon: g.lon, desde: b.desde, hasta: b.hasta, opciones })
        .select('*').single()
      if (ins.error) throw new ErrorPedido(400, 'guardar', /máximo/.test(ins.error.message) ? ins.error.message : 'No pude guardar el viaje.')
      return responder({ viaje: await armarYGuardar(supabase, ins.data, coloresEvitar, []) })
    }

    if (accion === 'regenerar' || accion === 'clima') {
      if (typeof b.viaje_id !== 'string' || !UUID.test(b.viaje_id)) throw new ErrorPedido(400, 'viaje', 'Falta el viaje.')
      const v = await supabase.from('viajes').select('*').eq('id', b.viaje_id).single()
      if (v.error) throw new ErrorPedido(404, 'viaje', 'No encontré ese viaje.')
      if (accion === 'regenerar') return responder({ viaje: await armarYGuardar(supabase, v.data, coloresEvitar, []) })
      // Solo clima: recalcula los días y avisos con las mismas prendas por día.
      const fechas: string[] = []
      for (let f = v.data.desde; f <= v.data.hasta; f = sumar(f, 1)) fechas.push(f)
      const climas = await climaDelViaje(v.data.lat, v.data.lon, v.data.ciudad, fechas)
      // deno-lint-ignore no-explicit-any
      const plan = (v.data.plan ?? []).map((d: any) => {
        const c = climas.get(d.fecha)
        return { ...d, temp_min: c?.clima?.temp_min, temp_max: c?.clima?.temp_max, lluvia: c?.clima?.lluvia_prob, aproximado: c?.aproximado ?? true }
      })
      const act = await supabase.from('viajes').update({ plan }).eq('id', v.data.id).select('*').single()
      if (act.error) throw new ErrorPedido(500, 'guardar', 'No pude actualizar el clima.')
      return responder({ viaje: act.data })
    }

    throw new ErrorPedido(400, 'accion_invalida', 'Acción desconocida (usa crear, regenerar o clima).')
  } catch (e) {
    if (e instanceof ErrorPedido) return responder({ error: e.message, codigo: e.codigo }, e.estado)
    console.error('maleta', e)
    return responder({ error: 'Algo falló al armar la maleta. Intenta de nuevo.', codigo: 'interno' }, 500)
  }
}))