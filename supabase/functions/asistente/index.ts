// Asistente del Armario IA dentro de la web (sin pasar por claude.ai).
// Recibe la conversación, se conecta al servidor MCP con el token de la persona
// (así RLS la limita a su ropa) y deja que un modelo con plan gratuito decida
// qué herramientas usar. El modelo se cambia con variables, sin tocar código:
//   LLM_API_KEY    llave del proveedor (obligatoria)
//   LLM_BASE_URL   API compatible con OpenAI (por defecto Gemini)
//   LLM_MODEL      modelo (por defecto gemini-flash-lite-latest: rápido y con más cupo gratis)
//   LLM_MODEL_RESPALDO  modelo para reintentar si el principal tarda o llega a su límite (por defecto gemini-flash-latest; cada modelo tiene su propio cupo)
//   ASISTENTE_POR_DIA  mensajes por persona en 24 h (por defecto 60), para que nadie gaste el cupo de todos
//   LLM_REASONING  cuánto "piensa" el modelo: none | low | medium | high (por defecto low en Gemini;
//                  "off" para no enviar el parámetro, por si el proveedor no lo acepta)
//
// Con { stream: true } responde en NDJSON (una línea JSON por evento) para que la web
// muestre el avance: {tipo:'pensando'} · {tipo:'herramientas', nombres} · {tipo:'fin', ...} · {tipo:'error', ...}
import 'jsr:@supabase/functions-js/edge-runtime.d.ts'

const MCP_URL = `${Deno.env.get('SUPABASE_URL')}/functions/v1/mcp`
const LLM_BASE = (Deno.env.get('LLM_BASE_URL') ?? 'https://generativelanguage.googleapis.com/v1beta/openai').replace(/\/$/, '')
const LLM_MODEL = Deno.env.get('LLM_MODEL') ?? 'gemini-flash-lite-latest'
const LLM_KEY = Deno.env.get('LLM_API_KEY')
const LLM_REASONING = Deno.env.get('LLM_REASONING') ?? (LLM_BASE.includes('googleapis.com') ? 'low' : 'off')
// Si el modelo principal no responde a tiempo o llega a su límite, se reintenta una vez con este. "off" para no reintentar.
const LLM_MODEL_RESPALDO = Deno.env.get('LLM_MODEL_RESPALDO') ?? (LLM_BASE.includes('googleapis.com') ? 'gemini-flash-latest' : 'off')

// No se exponen: ver_fotos devuelve imágenes (el modelo gratis trabaja en texto)
// y borrar prendas queda solo para la web y Claude, con confirmación explícita.
// mi_perfil tampoco: se precarga y va en las instrucciones (ahorra una vuelta del modelo).
const OCULTAS = new Set(['ver_fotos', 'eliminar_prenda', 'mi_perfil'])
const POR_DIA = Number(Deno.env.get('ASISTENTE_POR_DIA') ?? 60)
const MAX_VUELTAS = 6
const MAX_RESULTADO = 6000
const MAX_MENSAJES = 12
const MAX_TEXTO = 2000
const ESPERA_MCP = 25_000
const ESPERA_MODELO = 40_000

const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
}

class ErrorHttp extends Error {
  constructor(public estado: number, public codigo: string, mensaje: string) { super(mensaje) }
}

const responder = (cuerpo: unknown, estado = 200) =>
  new Response(JSON.stringify(cuerpo), { status: estado, headers: { ...CORS, 'Content-Type': 'application/json' } })

// deno-lint-ignore no-explicit-any
type Json = any

// Herramienta propia de la web (no está en el MCP): el modelo la usa para que el chat muestre las fotos.
const MOSTRAR = 'mostrar_outfits'
const FUNCION_MOSTRAR = {
  type: 'function',
  function: {
    name: MOSTRAR,
    description: 'Muestra en el chat las fotos de los outfits que recomiendas. Úsala SIEMPRE que propongas uno o más outfits concretos, ' +
      'con los prenda_id exactos (tómalos de generar_combinaciones o listar_prendas). Envíala en el mismo turno que tu respuesta final.',
    parameters: {
      type: 'object',
      properties: {
        outfits: {
          type: 'array',
          description: 'De 1 a 4 outfits, en el mismo orden en que los nombras en tu respuesta.',
          items: {
            type: 'object',
            properties: {
              titulo: { type: 'string', description: 'Nombre corto, por ejemplo "Opción 1: casual con capas"' },
              prenda_ids: { type: 'array', items: { type: 'string' }, description: 'Ids de las prendas del outfit' },
            },
            required: ['titulo', 'prenda_ids'],
          },
        },
      },
      required: ['outfits'],
    },
  },
}
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

/** Valida lo que mandó el modelo: solo ids con forma de uuid; RLS hace el resto al buscar las fotos. */
function leerOutfits(args: Json) {
  return (Array.isArray(args?.outfits) ? args.outfits : [])
    .map((o: Json) => ({
      titulo: String(o?.titulo ?? '').slice(0, 80),
      prenda_ids: [...new Set((Array.isArray(o?.prenda_ids) ? o.prenda_ids : []).filter((id: Json) => typeof id === 'string' && UUID.test(id)))].slice(0, 8),
    }))
    .filter((o: Json) => o.prenda_ids.length)
}

// Las herramientas y las instrucciones son iguales para todos: se guardan mientras la función siga activa.
let cache: { funciones: Json[]; instrucciones: string; version: string } | null = null

// --------------------------------------------------------------- cliente MCP mínimo (HTTP streamable, sin estado)
class ClienteMcp {
  private id = 0
  constructor(private token: string, private version = '2025-06-18') {}

  private async enviar(method: string, params: Json): Promise<Json> {
    const id = ++this.id
    let r: Response
    try {
      r = await fetch(MCP_URL, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Accept: 'application/json, text/event-stream',
          Authorization: `Bearer ${this.token}`,
          'Mcp-Protocol-Version': this.version,
        },
        body: JSON.stringify({ jsonrpc: '2.0', id, method, params }),
        signal: AbortSignal.timeout(ESPERA_MCP),
      })
    } catch (e) {
      throw new Error((e as Error).name === 'TimeoutError' ? `El servidor MCP no respondió a tiempo (${method}).` : (e as Error).message)
    }
    if (r.status === 401 || r.status === 403) throw new ErrorHttp(401, 'sin_sesion', 'Tu sesión venció. Vuelve a entrar.')
    if (!r.ok) throw new Error(`El servidor MCP respondió ${r.status}: ${(await r.text()).slice(0, 200)}`)

    const mensaje = (r.headers.get('Content-Type') ?? '').includes('text/event-stream') ? await leerSse(r, id) : await r.json()
    if (mensaje.error) throw new Error(mensaje.error.message)
    return mensaje.result
  }

  async iniciar() {
    const r = await this.enviar('initialize', {
      protocolVersion: this.version,
      capabilities: {},
      clientInfo: { name: 'armario-web', version: '1.1.0' },
    })
    this.version = r.protocolVersion ?? this.version
    return { instrucciones: r.instructions ?? '', version: this.version }
  }

  async herramientas(): Promise<Json[]> {
    return (await this.enviar('tools/list', {})).tools ?? []
  }

  async llamar(nombre: string, args: Json): Promise<string> {
    const r = await this.enviar('tools/call', { name: nombre, arguments: args })
    const texto = (r.content ?? [])
      .map((c: Json) => (c.type === 'text' ? c.text : `[${c.type} omitido]`))
      .join('\n')
    return (r.isError ? `Error: ${texto}` : compactar(texto)).slice(0, MAX_RESULTADO)
  }
}

/** Quita la indentación del JSON que devuelven las herramientas: menos tokens, respuesta más rápida. */
function compactar(texto: string) {
  try { return JSON.stringify(JSON.parse(texto)) } catch { return texto }
}

/** Lee un stream SSE hasta encontrar la respuesta con ese id y lo cierra (no espera a que el servidor lo cierre). */
async function leerSse(r: Response, id: number): Promise<Json> {
  const lector = r.body!.pipeThrough(new TextDecoderStream()).getReader()
  let pendiente = ''
  try {
    while (true) {
      const { value, done } = await lector.read()
      if (done) break
      pendiente += value
      let corte
      while ((corte = pendiente.indexOf('\n')) >= 0) {
        const linea = pendiente.slice(0, corte).trim()
        pendiente = pendiente.slice(corte + 1)
        if (!linea.startsWith('data:')) continue
        const m = JSON.parse(linea.slice(5))
        if (m.id === id) return m
      }
    }
  } finally {
    lector.cancel().catch(() => {})
  }
  throw new Error('El servidor MCP cerró la conexión sin responder.')
}

// --------------------------------------------------------------- esquemas → formato de funciones
// Gemini acepta un subconjunto de JSON Schema; se quitan las claves que rechaza.
const CLAVES = new Set(['type', 'description', 'properties', 'required', 'items', 'enum', 'minimum', 'maximum', 'nullable'])

function limpiar(s: Json): Json {
  if (Array.isArray(s)) return s.map(limpiar)
  if (!s || typeof s !== 'object') return s
  const out: Json = {}
  for (const [k, v] of Object.entries(s)) {
    if (!CLAVES.has(k)) continue
    if (k === 'properties') out.properties = Object.fromEntries(Object.entries(v as Json).map(([p, d]) => [p, limpiar(d)]))
    else if (k === 'type' && Array.isArray(v)) {
      out.type = v.find((t) => t !== 'null') ?? 'string'
      if (v.includes('null')) out.nullable = true
    } else out[k] = typeof v === 'object' ? limpiar(v) : v
  }
  if ('const' in s) out.enum = [s.const]
  if (Array.isArray(s.anyOf) && !out.type) Object.assign(out, limpiar(s.anyOf.find((o: Json) => o.type !== 'null') ?? {}))
  return out
}

function aFuncion(h: Json) {
  const params = limpiar(h.inputSchema ?? {})
  const tieneParams = params.properties && Object.keys(params.properties).length
  return {
    type: 'function',
    function: {
      name: h.name,
      description: h.description ?? h.title ?? h.name,
      ...(tieneParams ? { parameters: { type: 'object', ...params } } : {}),
    },
  }
}

// --------------------------------------------------------------- modelo
async function llamarModelo(modelo: string, mensajes: Json[], funciones: Json[]) {
  const inicio = Date.now()
  let r: Response
  try {
    r = await fetch(`${LLM_BASE}/chat/completions`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${LLM_KEY}` },
      body: JSON.stringify({
        model: modelo,
        messages: mensajes,
        tools: funciones,
        temperature: 0.6,
        ...(LLM_REASONING !== 'off' ? { reasoning_effort: LLM_REASONING } : {}),
      }),
      signal: AbortSignal.timeout(ESPERA_MODELO),
    })
  } catch (e) {
    const lento = (e as Error).name === 'TimeoutError'
    console.log('modelo', JSON.stringify({ modelo, ms: Date.now() - inicio, error: lento ? 'timeout' : (e as Error).message }))
    if (lento) throw new ErrorHttp(504, 'lento', 'El modelo tardó demasiado en responder. Intenta de nuevo.')
    throw e
  }
  const cuerpo = await r.text()
  console.log('modelo', JSON.stringify({ modelo, ms: Date.now() - inicio, estado: r.status, mensajes: mensajes.length, ...(r.ok ? {} : { error: cuerpo.slice(0, 300) }) }))
  if (r.status === 429) throw new ErrorHttp(429, 'limite', 'Se alcanzó el límite gratuito del asistente por ahora. Espera un minuto y vuelve a intentar.')
  if (r.status === 401 || r.status === 403) throw new ErrorHttp(500, 'llave_invalida', 'La llave del asistente (LLM_API_KEY) no es válida.')
  if (!r.ok) throw new Error(`El modelo respondió ${r.status}: ${cuerpo.slice(0, 300)}`)
  const j = JSON.parse(cuerpo)
  console.log('tokens', JSON.stringify(j.usage ?? {}))
  const m = j.choices?.[0]?.message
  if (!m) throw new Error('El modelo no devolvió respuesta.')
  return m
}

/** Modelo principal; si tarda, está saturado o llegó a su límite, una vez el de respaldo. */
async function preguntarModelo(mensajes: Json[], funciones: Json[]) {
  try {
    return await llamarModelo(LLM_MODEL, mensajes, funciones)
  } catch (e) {
    const reintentable = e instanceof ErrorHttp ? ['lento', 'limite'].includes(e.codigo) : /respondió (500|502|503|504)/.test((e as Error).message)
    if (!reintentable || LLM_MODEL_RESPALDO === 'off' || LLM_MODEL_RESPALDO === LLM_MODEL) throw e
    return await llamarModelo(LLM_MODEL_RESPALDO, mensajes, funciones)
  }
}

function sistema(instrucciones: string, perfil: string, detalle: string) {
  const hoy = new Date().toLocaleDateString('es-CO', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric', timeZone: 'America/Bogota' })
  return `${instrucciones}

Contexto: estás dentro de la web y app "Armario IA" (no en claude.ai). Hoy es ${hoy}, hora de Bogotá.
Perfil de la persona (ya cargado, no hace falta pedirlo con herramientas): ${perfil}
- Responde siempre en español, cercano y claro. ${detalle === 'detallada' ? 'Puedes dar explicaciones completas.' : 'Sé breve: máximo 6 a 8 líneas.'}
- Usa las herramientas para cualquier dato del armario, el clima o el historial. Nunca inventes prendas.
- Si necesitas varias herramientas independientes, pídelas todas a la vez en el mismo turno.
- Si falta un dato clave (por ejemplo qué va a hacer hoy), pregúntalo en una línea antes de proponer.
- Al proponer outfits, nombra las prendas exactas y en una frase di por qué funcionan. Usa viñetas con "- ".
- Siempre que propongas outfits concretos, llama también a ${MOSTRAR} con sus prenda_id, en el mismo turno que tu respuesta:
  así la persona ve las fotos. Si pide ver una prenda o un outfit guardado, también puedes usarla.
- Usa **negritas** solo para nombres de prendas u opciones. No muestres ids ni JSON.
- No puedes ver ni subir fotos ni borrar prendas aquí: eso se hace en "Mi armario".`
}

// --------------------------------------------------------------- conversación
async function conversar(mcp: ClienteMcp, mensajes: Json[], emitir: (e: Json) => void) {
  const usadas: string[] = []
  const outfits: Json[] = []
  const ms = { modelo: 0, herramientas: 0 }
  const funciones = [...cache!.funciones, FUNCION_MOSTRAR]
  for (let vuelta = 0; vuelta < MAX_VUELTAS; vuelta++) {
    emitir({ tipo: 'pensando' })
    let t = Date.now()
    const m = await preguntarModelo(mensajes, funciones)
    ms.modelo += Date.now() - t
    mensajes.push(m)
    const texto = (m.content ?? '').trim()
    const llamadas: Json[] = m.tool_calls ?? []
    for (const l of llamadas) {
      if (l.function?.name !== MOSTRAR) continue
      try { outfits.push(...leerOutfits(JSON.parse(l.function.arguments || '{}'))) } catch { /* argumentos inválidos: se ignoran */ }
    }
    // Termina si no pidió herramientas, o si solo pidió mostrar fotos y ya escribió su respuesta (ahorra una vuelta).
    if (!llamadas.length || (texto && llamadas.every((l) => l.function?.name === MOSTRAR))) {
      return { respuesta: texto || 'No tengo una respuesta para eso. ¿Me lo dices de otra forma?', herramientas: usadas, outfits: outfits.slice(0, 4), ms }
    }
    const nombres = llamadas.map((l: Json) => l.function?.name)
    emitir({ tipo: 'herramientas', nombres })
    t = Date.now()
    // Las herramientas que pide en un mismo turno se ejecutan en paralelo.
    const resultados = await Promise.all(m.tool_calls.map(async (llamada: Json) => {
      const nombre = llamada.function?.name
      if (nombre === MOSTRAR) return 'Listo: las fotos se muestran debajo de tu respuesta.'
      if (OCULTAS.has(nombre)) return 'Error: esa herramienta no está disponible aquí.'
      try {
        return await mcp.llamar(nombre, JSON.parse(llamada.function.arguments || '{}'))
      } catch (e) {
        if (e instanceof ErrorHttp) throw e
        return `Error: ${(e as Error).message}`
      }
    }))
    ms.herramientas += Date.now() - t
    m.tool_calls.forEach((llamada: Json, i: number) => {
      if (llamada.function?.name !== MOSTRAR) usadas.push(llamada.function?.name)
      mensajes.push({ role: 'tool', tool_call_id: llamada.id, name: llamada.function?.name, content: resultados[i] })
    })
  }
  return { respuesta: 'Me enredé consultando tu armario. ¿Puedes preguntarlo de forma más concreta?', herramientas: usadas, outfits: outfits.slice(0, 4), ms }
}

/** Reserva un uso de IA (tope diario por persona, atómico en la base). -1 = ya llegó al tope. */
async function reservarUso(cab: Record<string, string>, tipo: string, limite: number): Promise<number> {
  const r = await fetch(`${Deno.env.get('SUPABASE_URL')}/rest/v1/rpc/reservar_uso_ia`, {
    method: 'POST',
    headers: { ...cab, 'Content-Type': 'application/json' },
    body: JSON.stringify({ p_tipo: tipo, p_limite: limite }),
  })
  if (r.status === 401 || r.status === 403) { await r.body?.cancel(); throw new ErrorHttp(401, 'sin_sesion', 'Tu sesión venció. Vuelve a entrar.') }
  if (!r.ok) {
    console.log('reservar_uso_ia', r.status, (await r.text()).slice(0, 200))
    throw new ErrorHttp(500, 'sin_tabla', 'Falta preparar la base de datos (migración limites_y_seguridad).')
  }
  return Number(await r.json())
}

// --------------------------------------------------------------- servidor
Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: CORS })
  if (req.method !== 'POST') return responder({ error: 'Usa POST.' }, 405)
  const inicio = Date.now()

  try {
    const token = req.headers.get('Authorization')?.replace(/^Bearer\s+/i, '')
    if (!token) throw new ErrorHttp(401, 'sin_sesion', 'Inicia sesión para usar el asistente.')
    if (!LLM_KEY) throw new ErrorHttp(503, 'sin_llave', 'El asistente aún no está configurado (falta LLM_API_KEY).')

    const cuerpo = await req.json().catch(() => ({}))
    const historial = (Array.isArray(cuerpo.mensajes) ? cuerpo.mensajes : [])
      .filter((m: Json) => (m?.role === 'user' || m?.role === 'assistant') && typeof m.content === 'string' && m.content.trim())
      .slice(-MAX_MENSAJES)
      .map((m: Json) => ({ role: m.role, content: m.content.slice(0, MAX_TEXTO) }))
    if (!historial.length || historial.at(-1).role !== 'user') throw new ErrorHttp(400, 'sin_pregunta', 'Escribe una pregunta.')
    const apikey = req.headers.get('apikey') ?? Deno.env.get('SUPABASE_ANON_KEY') ?? ''
    if (await reservarUso({ apikey, Authorization: `Bearer ${token}` }, 'asistente', POR_DIA) < 0) {
      throw new ErrorHttp(429, 'tope_diario', `Ya le escribiste ${POR_DIA} mensajes al asistente en las últimas 24 horas. Mañana puedes seguir.`)
    }

    // Antes de gastar cupo del modelo: el perfil valida la sesión (401 si no es válida).
    // En paralelo, la primera vez, se cargan las herramientas y las instrucciones.
    const mcp = new ClienteMcp(token, cache?.version)
    const [perfil] = await Promise.all([
      mcp.llamar('mi_perfil', {}).catch((e) => {
        if (e instanceof ErrorHttp) throw e
        return '(no se pudo cargar; si lo necesitas, pregúntalo)'
      }),
      cache ? null : (async () => {
        const [{ instrucciones, version }, herramientas] = await Promise.all([mcp.iniciar(), mcp.herramientas()])
        cache = { instrucciones, version, funciones: herramientas.filter((h) => !OCULTAS.has(h.name)).map(aFuncion) }
      })(),
    ])
    const msMcp = Date.now() - inicio
    const mensajes: Json[] = [{ role: 'system', content: sistema(cache!.instrucciones, perfil, cuerpo.detalle) }, ...historial]

    if (!cuerpo.stream) {
      const r = await conversar(mcp, mensajes, () => {})
      return responder({ ...r, ms: { ...r.ms, inicio: msMcp, total: Date.now() - inicio } })
    }

    const codificar = new TextEncoder()
    const stream = new ReadableStream({
      async start(ctrl) {
        const emitir = (e: Json) => ctrl.enqueue(codificar.encode(JSON.stringify(e) + '\n'))
        try {
          const r = await conversar(mcp, mensajes, emitir)
          const ms = { ...r.ms, inicio: msMcp, total: Date.now() - inicio }
          console.log('asistente', JSON.stringify({ herramientas: r.herramientas, ms }))
          emitir({ tipo: 'fin', ...r, ms })
        } catch (e) {
          console.error(e)
          emitir(e instanceof ErrorHttp
            ? { tipo: 'error', error: e.message, codigo: e.codigo }
            : { tipo: 'error', error: 'El asistente tuvo un problema. Intenta de nuevo.' })
        } finally {
          ctrl.close()
        }
      },
    })
    return new Response(stream, { headers: { ...CORS, 'Content-Type': 'application/x-ndjson', 'Cache-Control': 'no-cache' } })
  } catch (e) {
    if (e instanceof ErrorHttp) return responder({ error: e.message, codigo: e.codigo }, e.estado)
    console.error(e)
    return responder({ error: 'El asistente tuvo un problema. Intenta de nuevo.' }, 500)
  }
})
