// "Sugerirme outfits" del lado del servidor, para la app Android (y cualquier cliente).
// Usa las mismas reglas que la web y el conector MCP (_shared/motor.ts, clima.ts, estilo.ts, planes.ts),
// así que con los mismos datos de entrada devuelve las mismas prendas que la pantalla Hoy de la web.
//
// Entrada (POST, JSON; todo opcional):
//   { solo_clima?, solo_clima_semana?, fecha? (AAAA-MM-DD, hoy en Bogotá por defecto), animo?, plan?, ocasion?, formalidad? (1-5),
//     sale_de_noche?, ciudad_destino?, evitar_ids?, incluir_prenda_id?, cantidad? (1-20, 9 por defecto) }
// Salida:
//   solo_clima: { clima }                       (no escribe nada)
//   solo_clima_semana: { pronosticos: Clima[] } (una consulta para los próximos 7 días; no escribe nada)
//   si no:      { dia, clima, condiciones, candidatos }
//               candidatos: [{ puntaje, razones, prendas: [{ id, nombre, categoria, grupo, colores, foto_path }] }]
//   error:      { error, codigo }
//
// Exige sesión (withSupabase auth 'user'): todas las consultas usan el token de la persona, así que RLS aplica.
import 'jsr:@supabase/functions-js/edge-runtime.d.ts'

import { withSupabase } from '@supabase/server'

import { geocodificar, pronostico, pronosticoSieteDias, type Clima } from '../_shared/clima.ts'
import { cargarEstilo } from '../_shared/estilo.ts'
import { generarCombinaciones, type Prenda } from '../_shared/motor.ts'
import { condicionesDeClima, formalidadSegunAnimo, PLANES } from '../_shared/planes.ts'

class ErrorPedido extends Error {
  constructor(public estado: number, public codigo: string, mensaje: string) { super(mensaje) }
}

const responder = (cuerpo: unknown, estado = 200) => Response.json(cuerpo, { status: estado })

const hoyBogota = () => new Date().toLocaleDateString('en-CA', { timeZone: 'America/Bogota' })
const esFecha = (f: unknown): f is string =>
  typeof f === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(f) && !Number.isNaN(Date.parse(`${f}T12:00:00Z`))
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

interface Pedido {
  solo_clima: boolean
  solo_clima_semana: boolean
  fecha: string
  animo: string | null
  plan: string | null
  ocasion?: string
  formalidad?: number
  sale_de_noche: boolean
  ciudad_destino: string | null
  latitud?: number
  longitud?: number
  evitar_ids: string[]
  incluir_prenda_id?: string
  cantidad: number
}

// deno-lint-ignore no-explicit-any
function leerPedido(b: any): Pedido {
  if (b === null || typeof b !== 'object' || Array.isArray(b)) throw new ErrorPedido(400, 'pedido_invalido', 'El pedido debe ser un objeto JSON.')
  const texto = (v: unknown, max: number) => (typeof v === 'string' && v.trim() ? v.trim().slice(0, max) : null)

  const fecha = b.fecha ?? hoyBogota()
  if (!esFecha(fecha)) throw new ErrorPedido(400, 'fecha_invalida', 'La fecha debe tener la forma AAAA-MM-DD.')

  // Plan y ánimo pueden ser texto libre (Claude los registra así con el conector): se guardan tal cual,
  // y solo los de las listas de la web (PLANES, ANIMOS) cambian la ocasión o la formalidad.
  const plan = texto(b.plan, 80)
  const animo = texto(b.animo, 80)
  let formalidad: number | undefined
  if (b.formalidad !== undefined && b.formalidad !== null) {
    formalidad = Number(b.formalidad)
    if (!Number.isInteger(formalidad) || formalidad < 1 || formalidad > 5) {
      throw new ErrorPedido(400, 'formalidad_invalida', 'La formalidad va de 1 a 5.')
    }
  }
  const ids = (v: unknown) => (Array.isArray(v) ? v.filter((x): x is string => typeof x === 'string' && UUID.test(x)).slice(0, 200) : [])
  const incluir = typeof b.incluir_prenda_id === 'string' && UUID.test(b.incluir_prenda_id) ? b.incluir_prenda_id : undefined
  const cantidad = b.cantidad === undefined ? 9 : Math.trunc(Number(b.cantidad))
  if (!Number.isFinite(cantidad) || cantidad < 1 || cantidad > 20) throw new ErrorPedido(400, 'cantidad_invalida', 'La cantidad va de 1 a 20.')
  let coordenadas: Pick<Pedido, 'latitud' | 'longitud'> = {}
  if (b.latitud !== undefined || b.longitud !== undefined) {
    if (typeof b.latitud !== 'number' || !Number.isFinite(b.latitud) || b.latitud < -90 || b.latitud > 90 ||
      typeof b.longitud !== 'number' || !Number.isFinite(b.longitud) || b.longitud < -180 || b.longitud > 180) {
      throw new ErrorPedido(400, 'ubicacion_invalida', 'La ubicación actual no es válida.')
    }
    coordenadas = { latitud: b.latitud, longitud: b.longitud }
  }

  return {
    solo_clima: b.solo_clima === true,
    solo_clima_semana: b.solo_clima_semana === true,
    fecha,
    animo,
    plan,
    ocasion: texto(b.ocasion, 40)?.toLowerCase() ?? undefined,
    formalidad,
    sale_de_noche: b.sale_de_noche === true,
    ciudad_destino: texto(b.ciudad_destino, 80),
    ...coordenadas,
    evitar_ids: ids(b.evitar_ids),
    incluir_prenda_id: incluir,
    cantidad,
  }
}

// deno-lint-ignore no-explicit-any
type Db = any

async function consultarSemanaClima(perfil: { ciudad: string | null; lat: number | null; lon: number | null }, p: Pedido): Promise<Clima[]> {
  let lat: number
  let lon: number
  let ciudad: string
  if (p.ciudad_destino) {
    const g = await geocodificar(p.ciudad_destino)
    if (!g) throw new ErrorPedido(400, 'ciudad', `No encontré la ciudad "${p.ciudad_destino}".`)
    lat = g.lat; lon = g.lon; ciudad = g.nombre
  } else if (p.latitud !== undefined && p.longitud !== undefined) {
    lat = p.latitud; lon = p.longitud; ciudad = 'Tu ubicación actual'
  } else {
    if (perfil.lat === null || perfil.lon === null) {
      throw new ErrorPedido(400, 'ciudad', 'Aún no tienes ciudad en tu perfil. Ponla en Ajustes para ver el clima.')
    }
    lat = perfil.lat; lon = perfil.lon; ciudad = perfil.ciudad ?? 'Tu ciudad'
  }
  try {
    return await pronosticoSieteDias(lat, lon, ciudad)
  } catch (e) {
    throw new ErrorPedido(502, 'clima', e instanceof Error ? e.message : 'No pude consultar el clima.')
  }
}

/** Clima del día en la ciudad destino o en la del perfil. Devuelve el motivo si no se pudo (igual se sugiere). */
async function consultarClima(perfil: { ciudad: string | null; lat: number | null; lon: number | null }, p: Pedido) {
  try {
    if (p.ciudad_destino) {
      const g = await geocodificar(p.ciudad_destino)
      if (!g) return { clima: null, aviso: `No encontré la ciudad "${p.ciudad_destino}".` }
      return { clima: await pronostico(g.lat, g.lon, g.nombre, p.fecha), aviso: null }
    }
    if (p.latitud !== undefined && p.longitud !== undefined) {
      return { clima: await pronostico(p.latitud, p.longitud, 'Tu ubicación actual', p.fecha), aviso: null }
    }
    if (perfil.lat === null || perfil.lon === null) {
      return { clima: null, aviso: 'Aún no tienes ciudad en tu perfil. Ponla en Ajustes para ver el clima.' }
    }
    return { clima: await pronostico(perfil.lat, perfil.lon, perfil.ciudad ?? 'Tu ciudad', p.fecha), aviso: null }
  } catch (e) {
    return { clima: null as Clima | null, aviso: e instanceof Error ? e.message : 'No pude consultar el clima.' }
  }
}

async function sugerir(supabase: Db, usuarioId: string, p: Pedido) {
  const { data: perfil, error: errPerfil } = await supabase.from('perfiles')
    .select('ciudad, lat, lon, colores_evitar').eq('id', usuarioId).single()
  if (errPerfil || !perfil) throw new ErrorPedido(500, 'perfil', 'No pude leer tu perfil.')

  if (p.solo_clima_semana) {
    return { pronosticos: await consultarSemanaClima(perfil, p) }
  }

  const { clima, aviso } = await consultarClima(perfil, p)
  if (p.solo_clima) {
    if (!clima) throw new ErrorPedido(502, 'clima', aviso ?? 'No pude consultar el clima.')
    return { clima }
  }

  // 1. El día queda registrado (igual que la web: un registro por persona y fecha).
  const { data: dia, error: errDia } = await supabase.from('dias')
    .upsert({
      usuario_id: usuarioId, fecha: p.fecha, animo: p.animo, planes: p.plan,
      sale_de_noche: p.sale_de_noche, ciudad_destino: p.ciudad_destino, clima,
    }, { onConflict: 'usuario_id,fecha' })
    .select().single()
  if (errDia) throw new ErrorPedido(500, 'dia', 'No pude guardar tu día.')

  // 2. Lo que se le pide al motor: plan → ocasión y formalidad; el ánimo ajusta la formalidad.
  const [ocasionPlan, formalidadPlan] = p.plan && p.plan in PLANES ? PLANES[p.plan] : [undefined, undefined]
  const ocasion = p.ocasion ?? ocasionPlan
  const base = p.formalidad ?? formalidadPlan
  const formalidad = base === undefined ? undefined : formalidadSegunAnimo(base, p.animo)
  const { temperatura, probLluvia } = condicionesDeClima(clima, p.sale_de_noche, p.animo)

  // 3. Armario (sin archivadas) y estilo aprendido.
  const [armario, estilo] = await Promise.all([
    supabase.from('v_prendas').select('*').neq('estado', 'archivada'),
    cargarEstilo(supabase),
  ])
  if (armario.error) throw new ErrorPedido(500, 'armario', 'No pude leer tu armario.')

  const candidatos = generarCombinaciones(armario.data as Prenda[], {
    ocasion, formalidad, temperatura, probLluvia,
    fecha: p.fecha,
    coloresEvitar: perfil.colores_evitar ?? [],
    evitarIds: p.evitar_ids, incluirPrendaId: p.incluir_prenda_id,
    cantidad: p.cantidad,
    estilo: estilo ?? undefined,
  })

  return {
    dia,
    clima,
    ...(aviso ? { aviso_clima: aviso } : {}),
    condiciones: { ocasion: ocasion ?? null, formalidad: formalidad ?? null, temperatura: temperatura ?? null, prob_lluvia: probLluvia },
    candidatos,
  }
}

Deno.serve(withSupabase({ auth: 'user' }, async (req, { supabase, userClaims }) => {
  try {
    if (req.method !== 'POST') throw new ErrorPedido(405, 'metodo', 'Usa POST.')
    let cuerpo: unknown = {}
    const texto = await req.text()
    if (texto.trim()) {
      try { cuerpo = JSON.parse(texto) } catch { throw new ErrorPedido(400, 'pedido_invalido', 'El pedido no es un JSON válido.') }
    }
    return responder(await sugerir(supabase, userClaims!.id, leerPedido(cuerpo)))
  } catch (e) {
    if (e instanceof ErrorPedido) return responder({ error: e.message, codigo: e.codigo }, e.estado)
    console.error('sugerir', e)
    return responder({ error: 'Algo falló al sugerir outfits. Intenta de nuevo.', codigo: 'interno' }, 500)
  }
}))
