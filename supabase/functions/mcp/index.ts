// Servidor MCP del Armario IA, desplegado como Supabase Edge Function.
// Claude (u otro cliente MCP) inicia sesión con OAuth contra Supabase Auth;
// todas las consultas usan el token del usuario, así que RLS limita cada quien a su ropa.
import 'jsr:@supabase/functions-js/edge-runtime.d.ts'

import { createMcpHandler, McpServer } from '@modelcontextprotocol/server'
import { pipeline } from '@supabase/middleware'
import { withOAuthProtectedResource, withSupabase } from '@supabase/server'
import { z } from 'zod'

import { geocodificar, pronostico, type Clima } from './clima.ts'
import { aprenderEstilo, generarCombinaciones, type Estilo, type Prenda } from './motor.ts'

// deno-lint-ignore no-explicit-any
type Db = any

const INSTRUCCIONES = `Gestionas el armario digital de la persona y le propones outfits.
- Empieza con \`mi_perfil\` para conocer su estilo, colores favoritos y los que evita.
- Para "¿qué me pongo?": pregunta (si no lo dijo) su ánimo, planes, si sale de noche o viaja; guárdalo con \`registrar_dia\`
  (que también trae el clima). Luego usa \`generar_combinaciones\`, elige 2-3 opciones considerando el contexto,
  su historial (\`historial\`) y sus gustos, y explica en una frase por qué funcionan. Guarda cada opción con \`proponer_outfit\`.
- Cuando elija o rechace una opción, usa \`responder_sugerencia\` (pide el motivo si la rechaza: así aprendes).
- Al registrar ropa desde una foto o descripción, deduce categoría, colores, estampado, formalidad (1-5) y calidez (1-5).
  Usa \`ver_catalogos\` para los nombres válidos. Confirma si algo es dudoso.
- Las fotos se suben desde la web o la app (no desde el chat). Si una prenda tiene foto_path, puedes mirarla con \`ver_fotos\`.
  Si la persona te manda una foto aquí, registra los datos con \`agregar_prenda\` y dile que suba la foto desde "Mi armario".
- Nunca borres prendas sin confirmación explícita.`

const ok = (data: unknown) => ({ content: [{ type: 'text' as const, text: JSON.stringify(data, null, 1) }] })

// deno-lint-ignore no-explicit-any
function revisar({ data, error }: { data: any; error: { message: string } | null }): any {
  if (error) throw new Error(error.message)
  return data
}

const BUCKET = 'prendas'

function aBase64(bytes: Uint8Array): string {
  let bin = ''
  for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode(...bytes.subarray(i, i + 0x8000))
  return btoa(bin)
}

const hoyBogota = () => new Date().toLocaleDateString('en-CA', { timeZone: 'America/Bogota' })

async function idsPorNombre(supabase: Db, tabla: 'categorias' | 'ocasiones', nombres: string[]) {
  const filas = revisar(await supabase.from(tabla).select('id, nombre')) as { id: number; nombre: string }[]
  const mapa = new Map(filas.map((f) => [f.nombre.toLowerCase(), f.id]))
  const faltan = nombres.filter((n) => !mapa.has(n.toLowerCase()))
  if (faltan.length) {
    throw new Error(`No existen en ${tabla}: ${faltan.join(', ')}. Válidos: ${filas.map((f) => f.nombre).join(', ')}`)
  }
  return nombres.map((n) => mapa.get(n.toLowerCase())!)
}

async function climaPara(supabase: Db, userId: string, fecha: string, ciudadDestino?: string | null): Promise<Clima> {
  if (ciudadDestino) {
    const g = await geocodificar(ciudadDestino)
    if (!g) throw new Error(`No encontré la ciudad "${ciudadDestino}"`)
    return pronostico(g.lat, g.lon, g.nombre, fecha)
  }
  const perfil = revisar(await supabase.from('perfiles').select('ciudad, lat, lon').eq('id', userId).single())
  return pronostico(perfil.lat, perfil.lon, perfil.ciudad, fecha)
}

const colores = z.array(z.string().trim().toLowerCase()).describe('En español y minúsculas, el dominante primero')

function construirServidor(supabase: Db, userId: string) {
  const server = new McpServer({ name: 'armario-ia', version: '1.0.0' }, { instructions: INSTRUCCIONES })

  // ----------------------------------------------------------------- perfil
  server.registerTool('mi_perfil', {
    title: 'Mi perfil',
    description: 'Perfil de la persona: apodo, ciudad, estilo, colores favoritos y colores que evita.',
    inputSchema: z.object({}),
    annotations: { readOnlyHint: true },
  }, async () => ok(revisar(await supabase.from('perfiles').select('*').eq('id', userId).single())))

  server.registerTool('actualizar_perfil', {
    title: 'Actualizar perfil',
    description: 'Actualiza apodo, ciudad, estilo (texto libre) o colores favoritos/evitados. Si cambia la ciudad, se ubica sola.',
    inputSchema: z.object({
      apodo: z.string().optional(),
      ciudad: z.string().optional(),
      estilo: z.string().optional(),
      colores_favoritos: colores.optional(),
      colores_evitar: colores.optional(),
    }),
  }, async ({ ciudad, ...resto }) => {
    const cambios: Record<string, unknown> = { ...resto }
    if (ciudad) {
      const g = await geocodificar(ciudad)
      if (!g) throw new Error(`No encontré la ciudad "${ciudad}"`)
      Object.assign(cambios, { ciudad: g.nombre, lat: g.lat, lon: g.lon })
    }
    return ok(revisar(await supabase.from('perfiles').update(cambios).eq('id', userId).select().single()))
  })

  server.registerTool('ver_catalogos', {
    title: 'Ver catálogos',
    description: 'Lista las categorías de ropa (con su grupo) y las ocasiones válidas.',
    inputSchema: z.object({}),
    annotations: { readOnlyHint: true },
  }, async () => ok({
    categorias: revisar(await supabase.from('categorias').select('nombre, grupo').order('orden')),
    ocasiones: revisar(await supabase.from('ocasiones').select('nombre').order('orden')).map((o: { nombre: string }) => o.nombre),
  }))

  // ----------------------------------------------------------------- prendas
  server.registerTool('agregar_prenda', {
    title: 'Agregar prenda',
    description: 'Registra una prenda en el armario. formalidad: 1 pijama/deporte · 2 casual · 3 smart casual · 4 oficina formal · 5 gala. ' +
      'calidez: 1 muy fresca (top de tiras) · 3 normal (camisa manga larga) · 5 muy abrigada (abrigo de lana).',
    inputSchema: z.object({
      nombre: z.string().min(1).max(120),
      categoria: z.string().describe('Nombre exacto del catálogo, ej. "jean", "blusa", "tenis"'),
      colores,
      estampado: z.string().default('liso'),
      material: z.string().optional(),
      formalidad: z.number().int().min(1).max(5).default(2),
      calidez: z.number().int().min(1).max(5).default(3),
      apta_lluvia: z.boolean().default(false),
      ocasiones: z.array(z.string()).default([]),
      notas: z.string().optional(),
    }),
  }, async ({ categoria, ocasiones, ...datos }) => {
    const [categoria_id] = await idsPorNombre(supabase, 'categorias', [categoria])
    const ocasionIds = ocasiones.length ? await idsPorNombre(supabase, 'ocasiones', ocasiones) : []
    const prenda = revisar(await supabase.from('prendas').insert({ ...datos, categoria_id }).select('id, nombre').single())
    if (ocasionIds.length) {
      revisar(await supabase.from('prenda_ocasiones').insert(ocasionIds.map((ocasion_id) => ({ prenda_id: prenda.id, ocasion_id }))))
    }
    return ok({ guardada: prenda, categoria, ocasiones })
  })

  server.registerTool('listar_prendas', {
    title: 'Listar prendas',
    description: 'Busca en el armario con filtros opcionales.',
    inputSchema: z.object({
      grupo: z.enum(['superior', 'inferior', 'completo', 'abrigo', 'calzado', 'accesorio', 'pijama', 'deporte']).optional(),
      categoria: z.string().optional(),
      color: z.string().optional(),
      ocasion: z.string().optional(),
      estado: z.enum(['disponible', 'lavanderia', 'prestada', 'archivada']).optional(),
      texto: z.string().optional().describe('Busca en el nombre y las notas'),
    }),
    annotations: { readOnlyHint: true },
  }, async (f) => {
    let q = supabase.from('v_prendas')
      .select('id, nombre, categoria, grupo, colores, estampado, formalidad, calidez, apta_lluvia, estado, favorita, veces_usada, ultimo_uso, ocasiones, foto_path')
      .order('grupo').order('nombre')
    if (f.grupo) q = q.eq('grupo', f.grupo)
    if (f.categoria) q = q.eq('categoria', f.categoria.toLowerCase())
    if (f.color) q = q.contains('colores', [f.color.toLowerCase()])
    if (f.ocasion) q = q.contains('ocasiones', [f.ocasion.toLowerCase()])
    if (f.estado) q = q.eq('estado', f.estado)
    if (f.texto) {
      const t = f.texto.replace(/[,()%*]/g, ' ').trim()
      q = q.or(`nombre.ilike.%${t}%,notas.ilike.%${t}%`)
    }
    return ok(revisar(await q))
  })

  server.registerTool('editar_prenda', {
    title: 'Editar prenda',
    description: 'Cambia datos de una prenda. Para marcarla en lavandería/prestada usa estado. Si envías ocasiones, reemplazan las actuales.',
    inputSchema: z.object({
      prenda_id: z.string().uuid(),
      nombre: z.string().optional(),
      categoria: z.string().optional(),
      colores: colores.optional(),
      estampado: z.string().optional(),
      material: z.string().optional(),
      formalidad: z.number().int().min(1).max(5).optional(),
      calidez: z.number().int().min(1).max(5).optional(),
      apta_lluvia: z.boolean().optional(),
      estado: z.enum(['disponible', 'lavanderia', 'prestada', 'archivada']).optional(),
      favorita: z.boolean().optional(),
      notas: z.string().optional(),
      ocasiones: z.array(z.string()).optional(),
    }),
  }, async ({ prenda_id, categoria, ocasiones, ...cambios }) => {
    const update: Record<string, unknown> = { ...cambios }
    if (categoria) [update.categoria_id] = await idsPorNombre(supabase, 'categorias', [categoria])
    let prenda = null
    if (Object.keys(update).length) {
      prenda = revisar(await supabase.from('prendas').update(update).eq('id', prenda_id).select('id, nombre').maybeSingle())
      if (!prenda) throw new Error('Esa prenda no existe en tu armario')
    }
    if (ocasiones) {
      const ids = await idsPorNombre(supabase, 'ocasiones', ocasiones)
      revisar(await supabase.from('prenda_ocasiones').delete().eq('prenda_id', prenda_id))
      if (ids.length) revisar(await supabase.from('prenda_ocasiones').insert(ids.map((ocasion_id) => ({ prenda_id, ocasion_id }))))
    }
    return ok(revisar(await supabase.from('v_prendas').select('*').eq('id', prenda_id).single()) ?? prenda)
  })

  server.registerTool('eliminar_prenda', {
    title: 'Eliminar prenda',
    description: 'Borra una prenda definitivamente (también de los outfits). Pide confirmación antes. Para guardarla sin borrar, usa editar_prenda con estado "archivada".',
    inputSchema: z.object({ prenda_id: z.string().uuid() }),
    annotations: { destructiveHint: true },
  }, async ({ prenda_id }) => {
    const borradas = revisar(await supabase.from('prendas').delete().eq('id', prenda_id).select('nombre, foto_path'))
    if (!borradas.length) return ok({ error: 'No encontrada' })
    if (borradas[0].foto_path) await supabase.storage.from(BUCKET).remove([borradas[0].foto_path])
    return ok({ eliminada: borradas[0].nombre })
  })

  server.registerTool('ver_fotos', {
    title: 'Ver fotos',
    description: 'Muestra las fotos de hasta 6 prendas para mirarlas antes de combinar o describirlas. ' +
      'Úsalo cuando el color o el estilo real importe, o cuando la persona pregunte cómo se ve algo.',
    inputSchema: z.object({ prenda_ids: z.array(z.string().uuid()).min(1).max(6) }),
    annotations: { readOnlyHint: true },
  }, async ({ prenda_ids }) => {
    const prendas = revisar(await supabase.from('prendas').select('id, nombre, foto_path').in('id', prenda_ids))
    const contenido: ({ type: 'text'; text: string } | { type: 'image'; data: string; mimeType: string })[] = []
    for (const p of prendas) {
      if (!p.foto_path) { contenido.push({ type: 'text', text: `${p.nombre}: sin foto` }); continue }
      const { data, error } = await supabase.storage.from(BUCKET).download(p.foto_path)
      if (error || !data) { contenido.push({ type: 'text', text: `${p.nombre}: no se pudo cargar la foto` }); continue }
      contenido.push({ type: 'text', text: `${p.nombre} (id ${p.id}):` })
      contenido.push({ type: 'image', data: aBase64(new Uint8Array(await data.arrayBuffer())), mimeType: data.type || 'image/jpeg' })
    }
    if (!contenido.length) contenido.push({ type: 'text', text: 'Ninguna de esas prendas existe en tu armario' })
    return { content: contenido }
  })

  server.registerTool('resumen_armario', {
    title: 'Resumen del armario',
    description: 'Cuántas prendas hay por grupo, colores dominantes, prendas en lavandería y las menos usadas.',
    inputSchema: z.object({}),
    annotations: { readOnlyHint: true },
  }, async () => {
    const prendas = revisar(await supabase.from('v_prendas').select('id, nombre, grupo, colores, estado, veces_usada, ultimo_uso')) as Prenda[]
    const porGrupo: Record<string, number> = {}
    const porColor: Record<string, number> = {}
    for (const p of prendas.filter((p) => p.estado !== 'archivada')) {
      porGrupo[p.grupo] = (porGrupo[p.grupo] ?? 0) + 1
      for (const c of p.colores) porColor[c] = (porColor[c] ?? 0) + 1
    }
    const activas = prendas.filter((p) => p.estado === 'disponible')
    return ok({
      total: prendas.length,
      por_grupo: porGrupo,
      colores_dominantes: Object.fromEntries(Object.entries(porColor).sort((a, b) => b[1] - a[1]).slice(0, 8)),
      no_disponibles: prendas.filter((p) => !['disponible', 'archivada'].includes(p.estado)).map((p) => ({ nombre: p.nombre, estado: p.estado })),
      menos_usadas: activas.sort((a, b) => a.veces_usada - b.veces_usada).slice(0, 5).map((p) => ({ id: p.id, nombre: p.nombre, veces_usada: p.veces_usada, ultimo_uso: p.ultimo_uso })),
    })
  })

  // ----------------------------------------------------------------- el día
  server.registerTool('clima', {
    title: 'Clima',
    description: 'Pronóstico por franjas (mañana, tarde, noche) para su ciudad o una ciudad de destino. Hasta 7 días adelante.',
    inputSchema: z.object({
      fecha: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional().describe('YYYY-MM-DD; por defecto hoy'),
      ciudad: z.string().optional().describe('Solo si es distinta a la suya (viaje)'),
    }),
    annotations: { readOnlyHint: true },
  }, async ({ fecha, ciudad }) => ok(await climaPara(supabase, userId, fecha ?? hoyBogota(), ciudad)))

  server.registerTool('registrar_dia', {
    title: 'Registrar el día',
    description: 'Guarda el contexto de un día (ánimo, planes, si sale de noche, si viaja) y le adjunta el pronóstico del clima. Devuelve el dia_id.',
    inputSchema: z.object({
      fecha: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
      animo: z.string().optional(),
      planes: z.string().optional(),
      sale_de_noche: z.boolean().default(false),
      ciudad_destino: z.string().optional(),
    }),
  }, async ({ fecha, ...contexto }) => {
    const dia = fecha ?? hoyBogota()
    let clima: Clima | null = null
    try { clima = await climaPara(supabase, userId, dia, contexto.ciudad_destino) } catch (_) { /* el clima es opcional */ }
    const fila = revisar(await supabase.from('dias')
      .upsert({ usuario_id: userId, fecha: dia, ...contexto, clima }, { onConflict: 'usuario_id,fecha' })
      .select('id, fecha, animo, planes, sale_de_noche, ciudad_destino, clima').single())
    return ok(fila)
  })

  // ----------------------------------------------------------------- outfits
  server.registerTool('generar_combinaciones', {
    title: 'Generar combinaciones',
    description: 'Arma outfits candidatos con puntaje (armonía de color, formalidad, estampados, clima, lluvia, ocasión, colores que evita y rotación). ' +
      'Si pasas dia_id usa su clima automáticamente (la temperatura más fría de las franjas en que estará fuera). ' +
      'También pesa su estilo aprendido (pintas que armó, usó o marcó favoritas; resta las que rechazó): la razón "va con tu estilo" lo indica. Tú eliges y explicas.',
    inputSchema: z.object({
      dia_id: z.string().uuid().optional(),
      ocasion: z.string().optional(),
      formalidad: z.number().int().min(1).max(5).optional(),
      temperatura: z.number().optional().describe('°C; si no hay dia_id'),
      prob_lluvia: z.number().min(0).max(100).optional(),
      incluir_prenda_id: z.string().uuid().optional().describe('Para "¿con qué combino esta prenda?"'),
      evitar_ids: z.array(z.string().uuid()).default([]),
      cantidad: z.number().int().min(1).max(10).default(5),
    }),
    annotations: { readOnlyHint: true },
  }, async (p) => {
    const [armario, perfil, estilo] = await Promise.all([
      supabase.from('v_prendas').select('*').then(revisar) as Promise<Prenda[]>,
      supabase.from('perfiles').select('colores_evitar').eq('id', userId).single().then(revisar),
      cargarEstilo(),
    ])
    let { temperatura, prob_lluvia } = p
    if (p.dia_id) {
      const dia = revisar(await supabase.from('dias').select('clima, sale_de_noche').eq('id', p.dia_id).single())
      const franjas = (dia.clima?.franjas ?? []).filter((f: { franja: string }) => dia.sale_de_noche || f.franja !== 'noche')
      if (franjas.length) {
        temperatura ??= Math.min(...franjas.map((f: { temp_min: number }) => f.temp_min))
        prob_lluvia ??= Math.max(...franjas.map((f: { lluvia_prob: number }) => f.lluvia_prob))
      }
    }
    const candidatos = generarCombinaciones(armario, {
      ocasion: p.ocasion?.toLowerCase(), formalidad: p.formalidad, temperatura, probLluvia: prob_lluvia,
      incluirPrendaId: p.incluir_prenda_id, evitarIds: p.evitar_ids, coloresEvitar: perfil.colores_evitar, cantidad: p.cantidad,
      estilo,
    })
    return ok({ condiciones: { temperatura, prob_lluvia, ocasion: p.ocasion, formalidad: p.formalidad }, candidatos })
  })

  /** Estilo aprendido de sus pintas (mismos pesos que docs/lib/estilo.js). Si falla, solo reglas. */
  async function cargarEstilo(): Promise<Estilo | undefined> {
    const { data, error } = await supabase.from('outfits')
      .select('favorito, origen, outfit_prendas(prendas(id, colores, formalidad)), usos(id), sugerencias(estado)')
      .order('creado', { ascending: false }).limit(300)
    if (error || !data) return undefined
    type Fila = { favorito: boolean; origen: string; outfit_prendas: { prendas: { id: string; colores: string[]; formalidad: number } | null }[]; usos: unknown[]; sugerencias: { estado: string }[] }
    return aprenderEstilo((data as unknown as Fila[]).map((o) => ({
      prendas: (o.outfit_prendas ?? []).map((op) => op.prendas).filter((x): x is NonNullable<typeof x> => !!x),
      peso: Math.min(o.usos?.length ?? 0, 3) + (o.favorito ? 1.5 : 0) + (o.origen === 'manual' ? 0.5 : 0) -
        (o.sugerencias ?? []).filter((s) => s.estado === 'rechazada').length * 1.5,
    })))
  }

  async function crearOutfit(prendaIds: string[], nombre: string, origen: 'ia' | 'manual') {
    const prendas = revisar(await supabase.from('v_prendas').select('id, grupo').in('id', prendaIds)) as { id: string; grupo: string }[]
    if (prendas.length !== new Set(prendaIds).size) throw new Error('Alguna prenda no existe en tu armario')
    const outfit = revisar(await supabase.from('outfits').insert({ nombre, origen }).select('id').single())
    const capa = (g: string) => (g === 'abrigo' ? 'abrigo' : g === 'calzado' ? 'calzado' : g === 'accesorio' ? 'accesorio' : 'base')
    revisar(await supabase.from('outfit_prendas').insert(prendas.map((pr) => ({ outfit_id: outfit.id, prenda_id: pr.id, capa: capa(pr.grupo) }))))
    return outfit.id as string
  }

  server.registerTool('proponer_outfit', {
    title: 'Proponer outfit',
    description: 'Guarda una opción que le estás recomendando (queda como sugerencia "propuesta"). Devuelve sugerencia_id.',
    inputSchema: z.object({
      prenda_ids: z.array(z.string().uuid()).min(1),
      explicacion: z.string().describe('Por qué funciona, en una o dos frases'),
      nombre: z.string().default(''),
      dia_id: z.string().uuid().optional(),
      puntaje: z.number().optional(),
    }),
  }, async ({ prenda_ids, explicacion, nombre, dia_id, puntaje }) => {
    const outfit_id = await crearOutfit(prenda_ids, nombre, 'ia')
    const s = revisar(await supabase.from('sugerencias').insert({ outfit_id, dia_id, explicacion, puntaje }).select('id').single())
    return ok({ sugerencia_id: s.id, outfit_id })
  })

  server.registerTool('responder_sugerencia', {
    title: 'Responder sugerencia',
    description: 'Registra si la persona aceptó o rechazó una sugerencia. Si la acepta, cuenta como uso de esas prendas.',
    inputSchema: z.object({
      sugerencia_id: z.string().uuid(),
      aceptada: z.boolean(),
      motivo_rechazo: z.string().optional().describe('"muy formal", "me da calor", "no me gusta el color"...'),
      valoracion: z.number().int().min(1).max(5).optional(),
    }),
  }, async ({ sugerencia_id, aceptada, motivo_rechazo, valoracion }) => {
    const s = revisar(await supabase.from('sugerencias')
      .update({ estado: aceptada ? 'aceptada' : 'rechazada', motivo_rechazo: aceptada ? null : motivo_rechazo })
      .eq('id', sugerencia_id).select('outfit_id, dia_id').maybeSingle())
    if (!s) throw new Error('Sugerencia no encontrada')
    if (aceptada) revisar(await supabase.from('usos').insert({ outfit_id: s.outfit_id, dia_id: s.dia_id, valoracion }))
    return ok({ registrado: aceptada ? 'aceptada (uso guardado)' : 'rechazada' })
  })

  server.registerTool('registrar_uso', {
    title: 'Registrar uso',
    description: 'Guarda lo que se puso (por prendas o un outfit existente) y cómo le fue. Suma un uso a cada prenda.',
    inputSchema: z.object({
      prenda_ids: z.array(z.string().uuid()).optional(),
      outfit_id: z.string().uuid().optional(),
      fecha: z.string().regex(/^\d{4}-\d{2}-\d{2}$/).optional(),
      valoracion: z.number().int().min(1).max(5).optional(),
      comentario: z.string().optional(),
      favorito: z.boolean().default(false).describe('Guardar el outfit como favorito'),
    }),
  }, async ({ prenda_ids, outfit_id, fecha, valoracion, comentario, favorito }) => {
    if (!outfit_id && !prenda_ids?.length) throw new Error('Envía prenda_ids o outfit_id')
    const id = outfit_id ?? await crearOutfit(prenda_ids!, '', 'manual')
    if (favorito) revisar(await supabase.from('outfits').update({ favorito: true }).eq('id', id))
    const uso = revisar(await supabase.from('usos').insert({ outfit_id: id, fecha: fecha ?? hoyBogota(), valoracion, comentario }).select('id').single())
    return ok({ uso_id: uso.id, outfit_id: id })
  })

  server.registerTool('historial', {
    title: 'Historial',
    description: 'Lo que ha usado recientemente (con valoración) y las sugerencias que rechazó con su motivo. Úsalo para no repetir y aprender sus gustos.',
    inputSchema: z.object({ limite: z.number().int().min(1).max(50).default(15) }),
    annotations: { readOnlyHint: true },
  }, async ({ limite }) => {
    const prendasDe = 'outfits(nombre, favorito, outfit_prendas(prendas(nombre)))'
    const [usos, rechazos] = await Promise.all([
      supabase.from('usos').select(`fecha, valoracion, comentario, ${prendasDe}`).order('fecha', { ascending: false }).limit(limite).then(revisar),
      supabase.from('sugerencias').select(`creado, motivo_rechazo, ${prendasDe}`).eq('estado', 'rechazada').order('creado', { ascending: false }).limit(limite).then(revisar),
    ])
    // deno-lint-ignore no-explicit-any
    const plano = (o: any) => o?.outfit_prendas?.map((op: any) => op.prendas?.nombre) ?? []
    return ok({
      // deno-lint-ignore no-explicit-any
      usos: usos.map((u: any) => ({ fecha: u.fecha, valoracion: u.valoracion, comentario: u.comentario, favorito: u.outfits?.favorito, prendas: plano(u.outfits) })),
      // deno-lint-ignore no-explicit-any
      rechazos: rechazos.map((r: any) => ({ fecha: r.creado.slice(0, 10), motivo: r.motivo_rechazo, prendas: plano(r.outfits) })),
    })
  })

  return server
}

Deno.serve(
  pipeline(
    [withOAuthProtectedResource(), withSupabase({ auth: 'user' })],
    async (req, { supabase, userClaims }) => {
      const handler = createMcpHandler(() => construirServidor(supabase, userClaims!.id))
      return handler.fetch(req)
    },
  ),
)
