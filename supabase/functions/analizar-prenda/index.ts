// "Rellenar con IA": mira la foto de una prenda y SUGIERE sus datos (no guarda nada).
// Recibe { imagen_base64 } (JPEG de ~768 px; acepta también data URL) y devuelve
// { sugerencia: { categoria_id, categoria, colores, estampado, formalidad, calidez, apta_lluvia,
//                 ocasiones: [{ id, nombre }], nombre_sugerido, confianza } }  o  { error, codigo }.
//
// Secretos (npx supabase secrets set ...):
//   NVIDIA_API_KEY     llave de build.nvidia.com (nivel gratis: ~40 solicitudes por minuto)
//   NVIDIA_VLM_MODEL   id exacto de un modelo de visión con Free Endpoint (se cambia sin tocar código)
//   NVIDIA_BASE_URL    opcional; por defecto https://integrate.api.nvidia.com/v1
import 'jsr:@supabase/functions-js/edge-runtime.d.ts'

const SUPABASE_URL = Deno.env.get('SUPABASE_URL')!
const LLAVE = Deno.env.get('NVIDIA_API_KEY')
// Limpia lo que suele colarse al copiar el id: espacios, comillas o el `"model":` del ejemplo de código.
const MODELO = Deno.env.get('NVIDIA_VLM_MODEL')?.trim().replace(/^"?model"?\s*:\s*/i, '').replace(/^["'`]+|["'`,]+$/g, '').trim()
const BASE = (Deno.env.get('NVIDIA_BASE_URL') ?? 'https://integrate.api.nvidia.com/v1').replace(/\/$/, '')
const MAX_BASE64 = 2_000_000 // ≈1,5 MB de imagen
const ESPERA_MODELO = 60_000

// Igual que COLORES (docs/app.js) y ESTAMPADOS (movil/src/constants/colores.ts)
const COLORES = ['negro', 'blanco', 'gris', 'beige', 'crema', 'hueso', 'camel', 'café', 'kaki', 'azul marino', 'azul', 'denim',
  'celeste', 'verde', 'verde oliva', 'rojo', 'vinotinto', 'rosado', 'lila', 'morado', 'amarillo', 'mostaza', 'naranja',
  'terracota', 'dorado', 'plateado']
const ESTAMPADOS = ['liso', 'rayas', 'cuadros', 'flores', 'puntos', 'animal print', 'gráfico', 'otro']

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
type Item = { id: number; nombre: string }

/** minúsculas, sin tildes ni espacios de más: para comparar con el catálogo */
const normal = (t: unknown) => String(t ?? '').toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/\s+/g, ' ').trim()

async function leer<T>(ruta: string, cabeceras: Record<string, string>): Promise<T> {
  const r = await fetch(`${SUPABASE_URL}/rest/v1/${ruta}`, { headers: cabeceras })
  if (r.status === 401 || r.status === 403) throw new ErrorHttp(401, 'sin_sesion', 'Tu sesión venció. Vuelve a entrar.')
  if (!r.ok) throw new ErrorHttp(500, 'catalogo', 'No pude leer el catálogo de prendas.')
  return r.json()
}

function instrucciones(categorias: Item[], ocasiones: Item[]) {
  return `Eres experto en moda. Mira la foto y describe la prenda PRINCIPAL (la más visible). Responde SOLO un objeto JSON, sin texto antes ni después, con esta forma exacta:
{"categoria": string, "colores": string[], "estampado": string, "formalidad": 1-5, "calidez": 1-5, "apta_lluvia": boolean, "ocasiones": string[], "nombre_sugerido": string, "confianza": 0-1}

Reglas (todo en español y en minúsculas):
- categoria: exactamente UNA de: ${categorias.map((c) => c.nombre).join(', ')}.
- colores: de 1 a 3, el dominante primero. Usa preferiblemente: ${COLORES.join(', ')}.
- estampado: uno de: ${ESTAMPADOS.join(', ')}.
- formalidad: 1 pijama o casa, 2 casual, 3 smart casual, 4 formal de oficina, 5 gala.
- calidez: 1 muy fresca, 2 fresca, 3 normal, 4 abriga, 5 muy abrigada.
- apta_lluvia: true solo si es impermeable o resiste el agua (impermeable, botas de caucho, paraguas…).
- ocasiones: de 1 a 4, de esta lista: ${ocasiones.map((o) => o.nombre).join(', ')}.
- nombre_sugerido: corto y descriptivo, máximo 5 palabras (ej. "jean azul clásico").
- confianza: qué tan seguro estás de la categoría y el color, de 0 a 1.`
}

/** Saca el primer objeto JSON del texto (algunos modelos lo envuelven en ``` o razonan antes). */
function extraerJson(texto: string): Json | null {
  const limpio = texto.replace(/<think>[\s\S]*?<\/think>/g, '')
  const inicio = limpio.indexOf('{'), fin = limpio.lastIndexOf('}')
  if (inicio < 0 || fin <= inicio) return null
  try { return JSON.parse(limpio.slice(inicio, fin + 1)) } catch { return null }
}

const entre1y5 = (v: unknown) => {
  const n = Math.round(Number(v))
  return Number.isFinite(n) ? Math.min(5, Math.max(1, n)) : null
}

/** Ajusta la respuesta al catálogo; null si no sirve (para reintentar). */
function validar(j: Json, categorias: Item[], ocasiones: Item[]) {
  if (!j || typeof j !== 'object') return null
  const categoria = categorias.find((c) => normal(c.nombre) === normal(j.categoria))
  if (!categoria) return null
  const vistos = new Set<string>()
  const colores = (Array.isArray(j.colores) ? j.colores : [j.colores])
    .map((c: unknown) => {
      const n = normal(c)
      return COLORES.find((k) => normal(k) === n) ?? n // el de la paleta si existe, con su tilde
    })
    .filter((c: string) => c && c.length <= 30 && !vistos.has(c) && vistos.add(c))
    .slice(0, 3)
  if (!colores.length) return null
  const formalidad = entre1y5(j.formalidad), calidez = entre1y5(j.calidez)
  if (formalidad === null || calidez === null) return null
  const estampado = ESTAMPADOS.find((e) => normal(e) === normal(j.estampado)) ?? 'otro'
  const nombresOc = new Set((Array.isArray(j.ocasiones) ? j.ocasiones : []).map(normal))
  return {
    categoria_id: categoria.id,
    categoria: categoria.nombre,
    colores,
    estampado,
    formalidad,
    calidez,
    apta_lluvia: j.apta_lluvia === true || j.apta_lluvia === 'true',
    ocasiones: ocasiones.filter((o) => nombresOc.has(normal(o.nombre))),
    nombre_sugerido: String(j.nombre_sugerido ?? '').trim().slice(0, 60) || `${categoria.nombre} ${colores[0]}`,
    confianza: Math.min(1, Math.max(0, Number(j.confianza) || 0)),
  }
}

async function preguntar(imagen: string, texto: string): Promise<string> {
  const inicio = Date.now()
  let r: Response
  try {
    r = await fetch(`${BASE}/chat/completions`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${LLAVE}`, Accept: 'application/json' },
      body: JSON.stringify({
        model: MODELO,
        // la imagen antes del texto
        messages: [{ role: 'user', content: [{ type: 'image_url', image_url: { url: imagen } }, { type: 'text', text: texto }] }],
        temperature: 0.1,
        max_tokens: 2048,
        stream: false,
      }),
      signal: AbortSignal.timeout(ESPERA_MODELO),
    })
  } catch (e) {
    console.log('modelo', JSON.stringify({ ms: Date.now() - inicio, error: (e as Error).name }))
    throw (e as Error).name === 'TimeoutError'
      ? new ErrorHttp(504, 'lento', 'La IA tardó demasiado. Intenta de nuevo.')
      : new ErrorHttp(502, 'sin_modelo', 'No pude conectarme con la IA. Intenta de nuevo.')
  }
  const cuerpo = await r.text()
  if (!r.ok) {
    // el id del modelo no es secreto, pero si parece una llave no se anota
    const id = MODELO?.startsWith('nvapi-') ? '(parece una llave, no un modelo)' : JSON.stringify(MODELO)
    console.log('modelo', JSON.stringify({ ms: Date.now() - inicio, estado: r.status, modelo: id, error: cuerpo.slice(0, 300) }))
  }
  if (r.status === 429) throw new ErrorHttp(429, 'limite', 'La IA está ocupada, intenta en un minuto.')
  if (r.status === 401 || r.status === 403) throw new ErrorHttp(500, 'llave_invalida', 'La llave de NVIDIA (NVIDIA_API_KEY) no es válida o venció.')
  // sin mostrar el valor del secreto: nunca se devuelve al cliente
  if (r.status === 404) throw new ErrorHttp(500, 'modelo_invalido', 'El modelo configurado no existe en NVIDIA. Revisa el secreto NVIDIA_VLM_MODEL.')
  if (!r.ok) throw new ErrorHttp(502, 'error_modelo', 'La IA no pudo analizar la foto. Llena los datos a mano.')
  const j = JSON.parse(cuerpo)
  const eleccion = j?.choices?.[0]
  const contenido = eleccion?.message?.content
  const salida = Array.isArray(contenido) ? contenido.map((p: Json) => p?.text ?? '').join('') : String(contenido ?? '')
  console.log('modelo', JSON.stringify({
    ms: Date.now() - inicio, estado: r.status, fin: eleccion?.finish_reason, largo: salida.length,
    razonamiento: String(eleccion?.message?.reasoning_content ?? eleccion?.message?.reasoning ?? '').length, uso: j?.usage,
  }))
  return salida
}

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: CORS })
  try {
    if (req.method !== 'POST') throw new ErrorHttp(405, 'metodo', 'Usa POST.')
    const token = req.headers.get('Authorization')?.replace(/^Bearer\s+/i, '')
    const apikey = req.headers.get('apikey') ?? Deno.env.get('SUPABASE_ANON_KEY') ?? ''
    if (!token) throw new ErrorHttp(401, 'sin_sesion', 'Inicia sesión para usar la IA.')
    if (!LLAVE || !MODELO) throw new ErrorHttp(503, 'sin_llave', 'Rellenar con IA aún no está configurado (faltan NVIDIA_API_KEY o NVIDIA_VLM_MODEL).')

    const cuerpo = await req.json().catch(() => null)
    let imagen = cuerpo?.imagen_base64
    if (typeof imagen !== 'string' || !imagen) throw new ErrorHttp(400, 'sin_imagen', 'Falta la foto.')
    if (imagen.length > MAX_BASE64) throw new ErrorHttp(413, 'muy_grande', 'La foto es demasiado grande.')
    if (!imagen.startsWith('data:')) imagen = `data:image/jpeg;base64,${imagen}`
    if (!/^data:image\/(jpeg|png|webp);base64,/.test(imagen)) throw new ErrorHttp(400, 'tipo', 'Usa una foto JPG, PNG o WebP.')

    // valida la sesión y lee el catálogo como la persona
    const usuario = await fetch(`${SUPABASE_URL}/auth/v1/user`, { headers: { apikey, Authorization: `Bearer ${token}` } })
    await usuario.body?.cancel()
    if (!usuario.ok) throw new ErrorHttp(401, 'sin_sesion', 'Tu sesión venció. Vuelve a entrar.')
    const cab = { apikey, Authorization: `Bearer ${token}` }
    const [categorias, ocasiones] = await Promise.all([
      leer<Item[]>('categorias?select=id,nombre&order=orden', cab),
      leer<Item[]>('ocasiones?select=id,nombre&order=orden', cab),
    ])

    const texto = instrucciones(categorias, ocasiones)
    const inicio = Date.now()
    for (let intento = 1; intento <= 2; intento++) {
      if (intento === 2 && Date.now() - inicio > 40_000) break // no hay tiempo para otro intento
      const respuesta = await preguntar(imagen, intento === 1 ? texto : `${texto}\n\nIMPORTANTE: tu respuesta anterior no era válida. Responde SOLO el JSON y usa exactamente los nombres de las listas.`)
      const sugerencia = validar(extraerJson(respuesta), categorias, ocasiones)
      if (sugerencia) return responder({ sugerencia })
      console.log('respuesta no válida', JSON.stringify({ intento, respuesta: respuesta.slice(0, 400) }))
    }
    throw new ErrorHttp(422, 'no_valida', 'La IA no reconoció bien la prenda. Llena los datos a mano.')
  } catch (e) {
    if (e instanceof ErrorHttp) return responder({ error: e.message, codigo: e.codigo }, e.estado)
    console.error(e)
    return responder({ error: 'Algo falló al analizar la foto. Llena los datos a mano.', codigo: 'interno' }, 500)
  }
})
