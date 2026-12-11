// "Armar mi pinta" para la app Android, con las mismas reglas que docs/armar.js (_shared/armar.ts).
//
// Entrada (POST, JSON):
//   { accion: 'paso', grupo, elegidas: [ids], fecha?, plan? }
//       → { prendas: [{ ...prenda de v_prendas, puntaje, combina }] }  (de ese grupo, "✨ Combina" primero)
//   { accion: 'analisis', elegidas: [ids], fecha?, plan?, momento? }
//       → { notas: string[], pregunta_ia: string }  (análisis con reglas y la pregunta para "Lo que dice la IA")
//   { accion: 'estilo' }
//       → { texto }  ("Lo que he aprendido de tu estilo", como describirEstilo en la web)
//   { accion: 'comprar', candidata: { categoria, grupo?, colores, estampado?, formalidad?, calidez?, apta_lluvia?, nombre? } }
//       → { combina_con, posibles, mejores, parecidas, veredicto, razones }  ("¿Me lo compro?", _shared/compras.ts)
//   { accion: 'huecos' }
//       → { huecos: [{ id, titulo, motivo, sugerencia, modelo, desbloquea }] }  (lo que le falta al armario, _shared/huecos.ts)
//   error: { error, codigo }
//
// Exige sesión (withSupabase auth 'user'): todas las consultas usan el token de la persona, así que RLS aplica.
import 'jsr:@supabase/functions-js/edge-runtime.d.ts'

import { withSupabase } from '@supabase/server'

import { analizar, ordenar, preguntaOpinion } from '../_shared/armar.ts'
import { evaluarCompra, type Candidata } from '../_shared/compras.ts'
import { huecos } from '../_shared/huecos.ts'
import { pronostico, type Clima } from '../_shared/clima.ts'
import { cargarEstilo, describirEstilo } from '../_shared/estilo.ts'
import type { Prenda } from '../_shared/motor.ts'
import { PLANES } from '../_shared/planes.ts'

class ErrorPedido extends Error {
  constructor(public estado: number, public codigo: string, mensaje: string) { super(mensaje) }
}
const responder = (cuerpo: unknown, estado = 200) => Response.json(cuerpo, { status: estado })

const ZONA = 'America/Bogota'
const hoyBogota = () => new Date().toLocaleDateString('en-CA', { timeZone: ZONA })
const esFecha = (f: unknown): f is string =>
  typeof f === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(f) && !Number.isNaN(Date.parse(`${f}T12:00:00Z`))
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const GRUPOS = new Set(['superior', 'inferior', 'completo', 'abrigo', 'calzado', 'accesorio'])
const GRUPOS_TODOS = new Set([...GRUPOS, 'pijama', 'deporte'])
const COLUMNAS = 'id, nombre, categoria, grupo, colores, estampado, formalidad, calidez, apta_lluvia, favorita, estado, veces_usada, ultimo_uso, foto_path, ocasiones'

/** "hoy" o "el martes, 8 dic" (nombreDia en docs/armar.js). */
function nombreDia(fecha: string) {
  if (fecha === hoyBogota()) return 'hoy'
  const texto = new Date(`${fecha}T12:00:00-05:00`).toLocaleDateString('es-CO', { weekday: 'long', day: 'numeric', month: 'short', timeZone: ZONA })
  return `el ${texto}`
}

// deno-lint-ignore no-explicit-any
type Db = any

async function cargarArmario(supabase: Db, elegidasIds: string[]) {
  // Para elegir: solo prendas disponibles (como la web). Las ya elegidas se leen aunque hayan cambiado de estado.
  const [disponibles, elegidas] = await Promise.all([
    supabase.from('v_prendas').select(COLUMNAS).eq('estado', 'disponible').order('nombre'),
    elegidasIds.length ? supabase.from('v_prendas').select(COLUMNAS).in('id', elegidasIds) : Promise.resolve({ data: [], error: null }),
  ])
  if (disponibles.error || elegidas.error) throw new ErrorPedido(500, 'armario', 'No pude leer tu armario.')
  const porId = new Map((elegidas.data as Prenda[]).map((p) => [p.id, p]))
  // en el orden en que se eligieron
  return { disponibles: disponibles.data as Prenda[], elegidas: elegidasIds.map((id) => porId.get(id)).filter((p): p is Prenda => !!p) }
}

Deno.serve(withSupabase({ auth: 'user' }, async (req, { supabase, userClaims }) => {
  try {
    if (req.method !== 'POST') throw new ErrorPedido(405, 'metodo', 'Usa POST.')
    // deno-lint-ignore no-explicit-any
    let b: any
    try { b = await req.json() } catch { throw new ErrorPedido(400, 'pedido_invalido', 'El pedido no es un JSON válido.') }
    if (!b || typeof b !== 'object') throw new ErrorPedido(400, 'pedido_invalido', 'El pedido debe ser un objeto JSON.')

    const accion = String(b.accion ?? '')
    const elegidasIds: string[] = Array.isArray(b.elegidas) ? b.elegidas.filter((x: unknown) => typeof x === 'string' && UUID.test(x)).slice(0, 20) : []
    const fecha = esFecha(b.fecha) ? b.fecha : hoyBogota()
    const plan = typeof b.plan === 'string' && b.plan in PLANES ? b.plan as string : null
    const momento = typeof b.momento === 'string' && b.momento.trim() ? b.momento.trim().slice(0, 140) : null
    const objetivo = plan ? PLANES[plan][1] : null

    const [perfil, estilo] = await Promise.all([
      supabase.from('perfiles').select('ciudad, lat, lon, colores_evitar').eq('id', userClaims!.id).single(),
      cargarEstilo(supabase),
    ])
    if (perfil.error) throw new ErrorPedido(500, 'perfil', 'No pude leer tu perfil.')
    const coloresEvitar: string[] = perfil.data.colores_evitar ?? []

    if (accion === 'estilo') return responder({ texto: describirEstilo(estilo) })

    if (accion === 'comprar' || accion === 'huecos') {
      // Todo lo que no está archivado (una prenda en la lavandería también cuenta como "ya la tienes").
      const todo = await supabase.from('v_prendas').select(COLUMNAS).neq('estado', 'archivada')
      if (todo.error) throw new ErrorPedido(500, 'armario', 'No pude leer tu armario.')
      const armario = todo.data as Prenda[]
      if (accion === 'huecos') return responder({ huecos: huecos(armario) })

      const c = b.candidata
      if (!c || typeof c !== 'object') throw new ErrorPedido(400, 'sin_candidata', 'Falta la prenda que quieres comprar.')
      const categoria = String(c.categoria ?? '').trim().slice(0, 60)
      if (!categoria) throw new ErrorPedido(400, 'sin_categoria', 'Falta el tipo de prenda.')
      let grupo = typeof c.grupo === 'string' && GRUPOS_TODOS.has(c.grupo) ? c.grupo : null
      if (!grupo) {
        const cat = await supabase.from('categorias').select('grupo').ilike('nombre', categoria).limit(1).maybeSingle()
        grupo = cat.data?.grupo ?? null
      }
      if (!grupo) throw new ErrorPedido(400, 'grupo_invalido', 'No reconozco ese tipo de prenda.')
      const num = (v: unknown, def: number) => (typeof v === 'number' && Number.isFinite(v) ? v : def)
      const candidata: Candidata = {
        nombre: typeof c.nombre === 'string' ? c.nombre.slice(0, 120) : undefined,
        categoria,
        grupo: grupo as Candidata['grupo'],
        colores: Array.isArray(c.colores) ? c.colores.filter((x: unknown) => typeof x === 'string').slice(0, 6) : [],
        estampado: typeof c.estampado === 'string' ? c.estampado.slice(0, 40) : 'liso',
        formalidad: num(c.formalidad, 2),
        calidez: num(c.calidez, 3),
        apta_lluvia: c.apta_lluvia === true,
      }
      return responder(evaluarCompra(armario, candidata, { coloresEvitar }))
    }

    if (accion === 'paso') {
      const grupo = String(b.grupo ?? '')
      if (!GRUPOS.has(grupo)) throw new ErrorPedido(400, 'grupo_invalido', 'Grupo desconocido.')
      const { disponibles, elegidas } = await cargarArmario(supabase, elegidasIds)
      const opciones = ordenar(disponibles.filter((p) => p.grupo === grupo), elegidas, { estilo, objetivo, coloresEvitar })
      return responder({ prendas: opciones.map(({ prenda, puntaje, combina }) => ({ ...prenda, puntaje, combina })) })
    }

    if (accion === 'analisis') {
      const { elegidas } = await cargarArmario(supabase, elegidasIds)
      if (!elegidas.length) throw new ErrorPedido(400, 'sin_prendas', 'Elige al menos una prenda.')
      // El clima no es obligatorio: si falla (o el día está a más de 7 días), el análisis lo omite.
      let clima: Clima | null = null
      if (perfil.data.lat !== null && perfil.data.lon !== null) {
        clima = await pronostico(perfil.data.lat, perfil.data.lon, perfil.data.ciudad ?? 'Tu ciudad', fecha).catch(() => null)
      }
      const ctx = {
        estilo, objetivo, coloresEvitar, clima, nombreDia: nombreDia(fecha),
        textoPlan: momento ?? plan?.toLowerCase() ?? null,
      }
      return responder({
        notas: analizar(elegidas, ctx),
        pregunta_ia: preguntaOpinion(elegidas, {
          ...ctx, descripcionEstilo: describirEstilo(estilo), momento, plan, conFecha: !!b.fecha,
        }),
      })
    }

    throw new ErrorPedido(400, 'accion_invalida', 'Acción desconocida (usa paso, analisis, estilo, comprar o huecos).')
  } catch (e) {
    if (e instanceof ErrorPedido) return responder({ error: e.message, codigo: e.codigo }, e.estado)
    console.error('armar', e)
    return responder({ error: 'Algo falló al armar la pinta. Intenta de nuevo.', codigo: 'interno' }, 500)
  }
}))
