// Retos y rachas (Fase 17), como RepositorioRetos en la app. El progreso se calcula con `usos`;
// en la base solo se guarda el reto (y lo que hace falta para medirlo después).
import { supabase, hoyBogota } from '../app.js'
import { tipoReto, racha, progresoReto, capsula, sumarDias } from './reglas.js'

/** Lo que te pusiste desde `desde`: [{ fecha, prendas: [ids], colores: [color principal de cada prenda] }]. */
async function usos(desde) {
  const { data, error } = await supabase.from('usos')
    .select('fecha, outfit_id, outfits(outfit_prendas(prenda_id, prendas(colores)))')
    .gte('fecha', desde).order('fecha', { ascending: true }).limit(1000)
  if (error) throw error
  return (data ?? []).map((u) => {
    const ops = u.outfits?.outfit_prendas ?? []
    return { fecha: u.fecha, prendas: ops.map((x) => x.prenda_id), colores: ops.map((x) => x.prendas?.colores?.[0]).filter(Boolean) }
  })
}

/** { racha, activo, progreso, cumplidos }. Al cumplirse o romperse el reto activo, queda cerrado en la base. */
export async function resumenRetos() {
  const hoy = hoyBogota()
  const { data, error } = await supabase.from('retos').select('id, tipo, inicio, fin, estado, datos')
    .order('creado', { ascending: false }).limit(50)
  if (error) throw error
  const retos = data ?? []
  const activo = retos.find((r) => r.estado === 'activo') ?? null
  const desde = [sumarDias(hoy, -400), activo?.inicio].filter(Boolean).sort()[0]
  const lista = await usos(desde)
  const n = racha(new Set(lista.map((u) => u.fecha)), hoy)
  const progreso = activo ? progresoReto(activo, lista, hoy) : null
  let activoFinal = activo
  if (activo && progreso && (progreso.cumplido || progreso.roto)) {
    const estado = progreso.cumplido ? 'cumplido' : 'abandonado'
    await supabase.from('retos').update({ estado }).eq('id', activo.id) // si falla, se intenta la próxima vez
    activoFinal = { ...activo, estado }
  }
  const cumplidos = [...retos.filter((r) => r.estado === 'cumplido'), ...(progreso?.cumplido ? [{ ...activo, estado: 'cumplido' }] : [])]
    .filter((r, i, a) => a.findIndex((x) => x.id === r.id) === i)
  return { racha: n, activo: activoFinal, progreso, cumplidos }
}

/** Empieza un reto (cierra el que esté activo). */
export async function empezarReto(tipo) {
  const t = tipoReto(tipo)
  if (!t) throw new Error('Ese reto no existe.')
  const hoy = hoyBogota()
  const datos = {}
  if (tipo === 'rescatar_10') {
    const { data, error } = await supabase.rpc('prendas_olvidadas', { dias: 60, limite: 50 })
    if (error) throw error
    datos.olvidadas = (data ?? []).map((p) => p.id)
    if (!datos.olvidadas.length) throw new Error('No tienes prendas olvidadas: ¡usas todo tu armario!')
  } else if (tipo === 'color_semana') {
    datos.colores_previos = [...new Set((await usos(sumarDias(hoy, -30))).flatMap((u) => u.colores))]
  } else if (tipo === 'capsula_15') {
    const { data, error } = await supabase.from('v_prendas').select('id, grupo, estado, veces_usada').neq('estado', 'archivada')
    if (error) throw error
    datos.prendas = capsula(data ?? [])
    if (datos.prendas.length < 8) throw new Error('Necesitas al menos 8 prendas disponibles para armar la cápsula.')
  }
  const cerrar = await supabase.from('retos').update({ estado: 'abandonado' }).eq('estado', 'activo')
  if (cerrar.error) throw cerrar.error
  const { error } = await supabase.from('retos').insert({ tipo, inicio: hoy, fin: sumarDias(hoy, t.dias - 1), datos })
  if (error) throw error
}

export async function abandonarReto(id) {
  const { error } = await supabase.from('retos').update({ estado: 'abandonado' }).eq('id', id)
  if (error) throw error
}
