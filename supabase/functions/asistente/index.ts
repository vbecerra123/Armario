// Asistente del Armario IA dentro de la web (sin pasar por claude.ai).
// Recibe la conversación, se conecta al servidor MCP con el token de la persona
// (así RLS la limita a su ropa) y deja que un modelo con plan gratuito decida
// qué herramientas usar. El modelo se cambia con variables, sin tocar código:
//   LLM_API_KEY   llave del proveedor (obligatoria)
//   LLM_BASE_URL  API compatible con OpenAI (por defecto Gemini)
//   LLM_MODEL     modelo (por defecto gemini-flash-latest)
import 'jsr:@supabase/functions-js/edge-runtime.d.ts'

const MCP_URL = `${Deno.env.get('SUPABASE_URL')}/functions/v1/mcp`
const LLM_BASE = (Deno.env.get('LLM_BASE_URL') ?? 'https://generativelanguage.googleapis.com/v1beta/openai').replace(/\/$/, '')
const LLM_MODEL = Deno.env.get('LLM_MODEL') ?? 'gemini-flash-latest'
const LLM_KEY = Deno.env.get('LLM_API_KEY')

// No se exponen: ver_fotos devuelve imágenes (el modelo gratis trabaja en texto)
// y borrar prendas queda solo para la web y Claude, con confirmación explícita.
const OCULTAS = new Set(['ver_fotos', 'eliminar_prenda'])
const MAX_VUELTAS = 6
const MAX_RESULTADO = 6000
const MAX_MENSAJES = 12
const MAX_TEXTO = 2000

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

// --------------------------------------------------------------- cliente MCP mínimo (HTTP streamable)
// deno-lint-ignore no-explicit-any
type Json = any

class ClienteMcp {
  private id = 0
  private sesion: string | null = null
  private version: string | null = null
  instrucciones = ''

  constructor(private token: string) {}

  private async enviar(method: string, params: Json, notificacion = false): Promise<Json> {
    const id = notificacion ? undefined : ++this.id
    const r = await fetch(MCP_URL, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json, text/event-stream',
        Authorization: `Bearer ${this.token}`,
        ...(this.sesion ? { 'Mcp-Session-Id': this.sesion } : {}),
        ...(this.version ? { 'Mcp-Protocol-Version': this.version } : {}),
      },
      body: JSON.stringify({ jsonrpc: '2.0', method, params, ...(id ? { id } : {}) }),
    })
    if (r.status === 401 || r.status === 403) throw new ErrorHttp(401, 'sin_sesion', 'Tu sesión venció. Vuelve a entrar.')
    this.sesion = r.headers.get('Mcp-Session-Id') ?? this.sesion
    if (notificacion) { await r.body?.cancel(); return }
    if (!r.ok) throw new Error(`El servidor MCP respondió ${r.status}: ${(await r.text()).slice(0, 200)}`)

    let mensaje: Json
    if ((r.headers.get('Content-Type') ?? '').includes('text/event-stream')) {
      for (const linea of (await r.text()).split('\n')) {
        if (!linea.startsWith('data:')) continue
        const m = JSON.parse(linea.slice(5))
        if (m.id === id) mensaje = m
      }
    } else {
      mensaje = await r.json()
    }
    if (!mensaje) throw new Error(`Sin respuesta del MCP a ${method}`)
    if (mensaje.error) throw new Error(mensaje.error.message)
    return mensaje.result
  }

  async iniciar() {
    const r = await this.enviar('initialize', {
      protocolVersion: '2025-06-18',
      capabilities: {},
      clientInfo: { name: 'armario-web', version: '1.0.0' },
    })
    this.version = r.protocolVersion
    this.instrucciones = r.instructions ?? ''
    await this.enviar('notifications/initialized', {}, true)
  }

  async herramientas(): Promise<Json[]> {
    return (await this.enviar('tools/list', {})).tools ?? []
  }

  async llamar(nombre: string, args: Json): Promise<string> {
    const r = await this.enviar('tools/call', { name: nombre, arguments: args })
    const texto = (r.content ?? [])
      .map((c: Json) => (c.type === 'text' ? c.text : `[${c.type} omitido]`))
      .join('\n')
    return (r.isError ? `Error: ${texto}` : texto).slice(0, MAX_RESULTADO)
  }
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
async function preguntarModelo(mensajes: Json[], funciones: Json[]) {
  const r = await fetch(`${LLM_BASE}/chat/completions`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${LLM_KEY}` },
    body: JSON.stringify({ model: LLM_MODEL, messages: mensajes, tools: funciones, temperature: 0.6 }),
  })
  if (r.status === 429) throw new ErrorHttp(429, 'limite', 'Se alcanzó el límite gratuito del asistente por ahora. Espera un minuto y vuelve a intentar.')
  if (r.status === 401 || r.status === 403) throw new ErrorHttp(500, 'llave_invalida', 'La llave del asistente (LLM_API_KEY) no es válida.')
  if (!r.ok) throw new Error(`El modelo respondió ${r.status}: ${(await r.text()).slice(0, 300)}`)
  const j = await r.json()
  const m = j.choices?.[0]?.message
  if (!m) throw new Error('El modelo no devolvió respuesta.')
  return m
}

function sistema(instrucciones: string, detalle: string) {
  const hoy = new Date().toLocaleDateString('es-CO', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric', timeZone: 'America/Bogota' })
  return `${instrucciones}

Contexto: estás dentro de la web y app "Armario IA" (no en claude.ai). Hoy es ${hoy}, hora de Bogotá.
- Responde siempre en español, cercano y claro. ${detalle === 'detallada' ? 'Puedes dar explicaciones completas.' : 'Sé breve: máximo 6 a 8 líneas.'}
- Usa las herramientas para cualquier dato del armario, el clima o el historial. Nunca inventes prendas.
- Si falta un dato clave (por ejemplo qué va a hacer hoy), pregúntalo en una línea antes de proponer.
- Al proponer outfits, nombra las prendas exactas y en una frase di por qué funcionan. Usa viñetas con "- ".
- Usa **negritas** solo para nombres de prendas u opciones. No muestres ids ni JSON.
- No puedes ver ni subir fotos ni borrar prendas aquí: eso se hace en "Mi armario".`
}

// --------------------------------------------------------------- servidor
Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: CORS })
  if (req.method !== 'POST') return responder({ error: 'Usa POST.' }, 405)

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

    // Primero el MCP: valida la sesión antes de gastar cupo del modelo.
    const mcp = new ClienteMcp(token)
    await mcp.iniciar()
    const funciones = (await mcp.herramientas()).filter((h) => !OCULTAS.has(h.name)).map(aFuncion)

    const mensajes: Json[] = [{ role: 'system', content: sistema(mcp.instrucciones, cuerpo.detalle) }, ...historial]
    const usadas: string[] = []

    for (let vuelta = 0; vuelta < MAX_VUELTAS; vuelta++) {
      const m = await preguntarModelo(mensajes, funciones)
      mensajes.push(m)
      if (!m.tool_calls?.length) {
        return responder({ respuesta: (m.content ?? '').trim() || 'No tengo una respuesta para eso. ¿Me lo dices de otra forma?', herramientas: usadas })
      }
      for (const llamada of m.tool_calls) {
        const nombre = llamada.function?.name
        let resultado: string
        if (OCULTAS.has(nombre)) resultado = 'Error: esa herramienta no está disponible aquí.'
        else {
          try {
            resultado = await mcp.llamar(nombre, JSON.parse(llamada.function.arguments || '{}'))
          } catch (e) {
            if (e instanceof ErrorHttp) throw e
            resultado = `Error: ${(e as Error).message}`
          }
        }
        usadas.push(nombre)
        mensajes.push({ role: 'tool', tool_call_id: llamada.id, name: nombre, content: resultado })
      }
    }
    return responder({ respuesta: 'Me enredé consultando tu armario. ¿Puedes preguntarlo de forma más concreta?', herramientas: usadas })
  } catch (e) {
    if (e instanceof ErrorHttp) return responder({ error: e.message, codigo: e.codigo }, e.estado)
    console.error(e)
    return responder({ error: 'El asistente tuvo un problema. Intenta de nuevo.', detalle: (e as Error).message }, 500)
  }
})
