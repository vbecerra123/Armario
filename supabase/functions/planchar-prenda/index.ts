// "Planchar con IA": deja la prenda como recién planchada y bonita (sin arrugas, bien acomodada,
// fondo crema de catálogo) sin cambiar la prenda. Lo pide la persona con un botón; no guarda nada en Storage:
// la app muestra Antes/Después y sube la elegida al guardar.
// Recibe { imagen: base64 o data URL (JPEG/PNG/WebP, ~1024 px), imagen_pequena: igual pero de máx. 500 px }
// y devuelve { imagen: base64, mime, modelo } o { error, codigo }.
//
// Proveedores, en el orden de PLANCHAR_CON (por defecto solo "cloudflare", que es gratis):
//   cloudflare  Workers AI, @cf/black-forest-labs/flux-2-klein-4b. Gratis: 10.000 "neuronas" al día por cuenta
//               (≈ 100 fotos de 768×1024 entre todas las personas). La foto de entrada debe ser menor de 512×512.
//   gemini      Google (de pago). Solo si se agrega: PLANCHAR_CON=cloudflare,gemini
//
// Secretos (npx supabase secrets set ...):
//   CLOUDFLARE_ACCOUNT_ID, CLOUDFLARE_API_TOKEN   cuenta gratis de Cloudflare; token con permiso "Workers AI"
//   PLANCHAR_CON     opcional; proveedores separados por coma (por defecto cloudflare)
//   GEMINI_API_KEY   llave de Google AI Studio (si falta, usa LLM_API_KEY, la del asistente).
//                    Los modelos de imagen suelen NO tener cupo gratis: la llave necesita facturación activa.
//   IMG_MODEL        opcional; ids separados por coma que se prueban en orden si uno no existe o está ocupado
//                    (por defecto gemini-3.1-flash-image-preview,gemini-2.5-flash-image)
//   PLANCHADOS_POR_DIA  tope por persona en 24 h (por defecto 10), para que nadie gaste el cupo de todos.
//                    Se cuenta en usos_ia (tipo 'planchar'); cuenta cada intento, aunque la IA falle.
import 'jsr:@supabase/functions-js/edge-runtime.d.ts'

const SUPABASE_URL = Deno.env.get('SUPABASE_URL')!
const LLAVE = Deno.env.get('GEMINI_API_KEY') ?? Deno.env.get('LLM_API_KEY')
const CF_CUENTA = Deno.env.get('CLOUDFLARE_ACCOUNT_ID')?.trim()
const CF_TOKEN = Deno.env.get('CLOUDFLARE_API_TOKEN')?.trim()
const CF_MODELO = '@cf/black-forest-labs/flux-2-klein-4b'
const PROVEEDORES = (Deno.env.get('PLANCHAR_CON')?.trim() || 'cloudflare').split(',').map((p) => p.trim().toLowerCase())
  .filter((p) => (p === 'cloudflare' && CF_CUENTA && CF_TOKEN) || (p === 'gemini' && LLAVE))
const MODELOS = (Deno.env.get('IMG_MODEL')?.trim() || 'gemini-3.1-flash-image-preview,gemini-2.5-flash-image')
  .split(',').map((m) => m.trim()).filter(Boolean)
const POR_DIA = Number(Deno.env.get('PLANCHADOS_POR_DIA') ?? 10)
const MAX_BASE64 = 4_000_000 // ≈3 MB de imagen; la app manda ≈200–400 KB
const PRESUPUESTO = 120_000 // la web espera 140 s
const TIPOS = new Set(['image/jpeg', 'image/png', 'image/webp'])

const INSTRUCCIONES = `Edit this photo into a clean catalog photo of the same clothing item or accessory.
The source photo is the only authority for the garment's color. Color fidelity is the highest priority:
preserve the exact original hue, shade, saturation, and color variation. Do not recolor, color-correct,
white-balance, brighten, darken, desaturate, or enhance the garment's colors. Do not interpret the color
from its name or from the background. Change only the garment's wrinkles and arrangement; preserve its
original fabric appearance and natural color variation. If a wrinkle or fold is difficult to remove without
changing the garment's color or details, keep it rather than inventing a replacement.
Make the garment look freshly ironed and neatly presented:
- Remove wrinkles, creases, crumples and fold marks; the fabric should look smooth, steamed and well cared for.
- Arrange it neatly and symmetrically, front view, as if on an invisible mannequin or laid perfectly flat:
  collar, sleeves, straps and hem straight and aligned, natural drape.
- Remove everything that is not the garment: background, hanger, hands, person, furniture, other objects.
- Solid warm off-white background (#F4F1EC) with a very soft, natural shadow; garment centered, filling about 80% of the frame.
- Soft, even studio lighting that does not alter the garment's original colors.
Keep the garment IDENTICAL: same colors and shades, pattern, print, texture, material, logos, text, buttons, zippers,
pockets, seams, length and proportions. Do not recolor, redesign, add or remove any detail. If there are several
garments, keep only the main one. Return only the edited image.`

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

/** FLUX.2 [klein] 4B en Cloudflare Workers AI (gratis). `imagen` debe ser menor de 512×512. */
async function pedirCloudflare(espera: number, imagen: string, mime: string) {
  if (!/^[0-9a-f]{32}$/i.test(CF_CUENTA ?? '')) {
    throw new ErrorHttp(500, 'cuenta_invalida', 'CLOUDFLARE_ACCOUNT_ID no es un Account ID (32 letras y números, no el correo). Cópialo del panel de Cloudflare.')
  }
  const inicio = Date.now()
  const form = new FormData()
  form.append('prompt', `${INSTRUCCIONES}\nThe garment to edit is image 0.`)
  form.append('input_image_0', new Blob([Uint8Array.from(atob(imagen), (c) => c.charCodeAt(0))], { type: mime }), 'prenda')
  form.append('width', '768')
  form.append('height', '1024')
  let r: Response
  try {
    r = await fetch(`https://api.cloudflare.com/client/v4/accounts/${CF_CUENTA}/ai/run/${CF_MODELO}`, {
      method: 'POST', headers: { Authorization: `Bearer ${CF_TOKEN}` }, body: form, signal: AbortSignal.timeout(espera),
    })
  } catch (e) {
    console.log('modelo', JSON.stringify({ modelo: CF_MODELO, ms: Date.now() - inicio, error: (e as Error).name }))
    throw (e as Error).name === 'TimeoutError'
      ? new ErrorHttp(504, 'lento', 'La IA tardó demasiado. Intenta de nuevo.')
      : new ErrorHttp(502, 'sin_modelo', 'No pude conectarme con la IA. Intenta de nuevo.')
  }
  const tipo = r.headers.get('content-type') ?? ''
  if (r.ok && tipo.startsWith('image/')) {
    // por si responde la imagen directa en vez de JSON
    const bytes = new Uint8Array(await r.arrayBuffer())
    let bin = ''
    for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode(...bytes.subarray(i, i + 0x8000))
    console.log('modelo', JSON.stringify({ modelo: CF_MODELO, ms: Date.now() - inicio, estado: r.status, tipo }))
    return { imagen: btoa(bin), mime: tipo.split(';')[0] }
  }
  const texto = await r.text()
  console.log('modelo', JSON.stringify({ modelo: CF_MODELO, ms: Date.now() - inicio, estado: r.status, ...(r.ok ? {} : { error: texto.slice(0, 400) }) }))
  if (r.status === 429 || /neuron|daily|quota|limit/i.test(r.ok ? '' : texto)) {
    throw new ErrorHttp(429, 'limite', 'Se acabó el cupo gratis de hoy para planchar fotos. Mañana se renueva.')
  }
  if (r.status === 401 || r.status === 403) throw new ErrorHttp(500, 'llave_invalida', 'El token de Cloudflare no es válido o no tiene permiso de Workers AI.')
  if (!r.ok) throw new ErrorHttp(502, 'error_modelo', 'La IA no pudo procesar la foto. Intenta con otra.')
  const j = JSON.parse(texto)
  const salida = j?.result?.image ?? j?.image
  if (typeof salida !== 'string' || !salida) {
    console.log('sin imagen', texto.slice(0, 300))
    throw new ErrorHttp(422, 'sin_imagen', 'La IA no devolvió una imagen. Prueba con una foto donde la prenda se vea completa.')
  }
  const crudo = salida.replace(/^data:[^;]+;base64,/, '')
  return { imagen: crudo, mime: crudo.startsWith('/9j/') ? 'image/jpeg' : crudo.startsWith('iVBOR') ? 'image/png' : 'image/jpeg' }
}

async function pedir(modelo: string, espera: number, imagen: string, mime: string) {
  const inicio = Date.now()
  let r: Response
  try {
    r = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(modelo)}:generateContent`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-goog-api-key': LLAVE! },
      body: JSON.stringify({
        contents: [{ parts: [{ text: INSTRUCCIONES }, { inline_data: { mime_type: mime, data: imagen } }] }],
        generationConfig: { responseModalities: ['TEXT', 'IMAGE'], imageConfig: { aspectRatio: '3:4' } },
      }),
      signal: AbortSignal.timeout(espera),
    })
  } catch (e) {
    console.log('modelo', JSON.stringify({ modelo, ms: Date.now() - inicio, error: (e as Error).name }))
    throw (e as Error).name === 'TimeoutError'
      ? new ErrorHttp(504, 'lento', 'La IA tardó demasiado. Intenta de nuevo.')
      : new ErrorHttp(502, 'sin_modelo', 'No pude conectarme con la IA. Intenta de nuevo.')
  }
  const texto = await r.text()
  console.log('modelo', JSON.stringify({ modelo, ms: Date.now() - inicio, estado: r.status, ...(r.ok ? {} : { error: texto.slice(0, 400) }) }))
  if (r.status === 404) throw new ErrorHttp(503, 'modelo_invalido', 'El modelo de imágenes no está disponible. Intenta más tarde.')
  if (r.status === 429) {
    // "limit: 0" = la llave no tiene cupo para imágenes (nivel gratis)
    throw /limit:\s*0\b/.test(texto)
      ? new ErrorHttp(402, 'sin_cupo', 'La llave de Google no tiene cupo para editar imágenes: hay que activar la facturación en Google AI Studio.')
      : new ErrorHttp(429, 'limite', 'La IA está ocupada. Intenta en un minuto.')
  }
  if (r.status === 401 || r.status === 403) throw new ErrorHttp(500, 'llave_invalida', 'La llave de Google no es válida o no tiene permiso para este modelo.')
  if (!r.ok) throw new ErrorHttp(502, 'error_modelo', 'La IA no pudo procesar la foto. Intenta con otra.')
  const datos = JSON.parse(texto)
  const partes = datos?.candidates?.[0]?.content?.parts ?? []
  const parte = partes.find((p: { inlineData?: { data?: string } }) => p.inlineData?.data)
  if (!parte) {
    console.log('sin imagen', JSON.stringify({ modelo, fin: datos?.candidates?.[0]?.finishReason, bloqueo: datos?.promptFeedback ?? null }))
    throw new ErrorHttp(422, 'sin_imagen', 'La IA no devolvió una imagen. Prueba con una foto donde la prenda se vea completa.')
  }
  return { imagen: parte.inlineData.data as string, mime: (parte.inlineData.mimeType as string) ?? 'image/png' }
}

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: CORS })
  try {
    if (req.method !== 'POST') throw new ErrorHttp(405, 'metodo', 'Usa POST.')
    const token = req.headers.get('Authorization')?.replace(/^Bearer\s+/i, '')
    const apikey = req.headers.get('apikey') ?? Deno.env.get('SUPABASE_ANON_KEY') ?? ''
    if (!token) throw new ErrorHttp(401, 'sin_sesion', 'Inicia sesión para usar la IA.')
    if (!PROVEEDORES.length) throw new ErrorHttp(503, 'sin_llave', 'Planchar con IA aún no está configurado (faltan CLOUDFLARE_ACCOUNT_ID y CLOUDFLARE_API_TOKEN).')

    const cuerpo = await req.json().catch(() => null)
    let imagen: unknown = cuerpo?.imagen
    let mime = typeof cuerpo?.mime === 'string' ? cuerpo.mime : 'image/jpeg'
    if (typeof imagen === 'string' && imagen.startsWith('data:')) {
      const m = /^data:([^;]+);base64,(.*)$/s.exec(imagen)
      if (m) { mime = m[1]; imagen = m[2] }
    }
    if (typeof imagen !== 'string' || !imagen) throw new ErrorHttp(400, 'sin_imagen', 'Falta la foto.')
    let pequena: unknown = cuerpo?.imagen_pequena
    let mimePequena = mime
    if (typeof pequena === 'string' && pequena.startsWith('data:')) {
      const m = /^data:([^;]+);base64,(.*)$/s.exec(pequena)
      if (m) { mimePequena = m[1]; pequena = m[2] }
    }
    if (typeof pequena !== 'string' || !pequena || pequena.length > MAX_BASE64 || !TIPOS.has(mimePequena)) pequena = null
    if (imagen.length > MAX_BASE64) throw new ErrorHttp(413, 'muy_grande', 'La foto es demasiado grande.')
    if (!TIPOS.has(mime)) throw new ErrorHttp(400, 'tipo', 'Usa una foto JPG, PNG o WebP.')

    const cab = { apikey, Authorization: `Bearer ${token}` }
    const usuario = await fetch(`${SUPABASE_URL}/auth/v1/user`, { headers: cab })
    await usuario.body?.cancel()
    if (!usuario.ok) throw new ErrorHttp(401, 'sin_sesion', 'Tu sesión venció. Vuelve a entrar.')
    if (await reservarUso(cab, 'planchar', POR_DIA) < 0) {
      throw new ErrorHttp(429, 'tope_diario', `Ya planchaste ${POR_DIA} fotos con IA en las últimas 24 horas. Mañana puedes seguir.`)
    }

    // modelos en orden: si uno no existe, está ocupado o falla, el siguiente (sin pasar del presupuesto)
    const reintentables = new Set(['modelo_invalido', 'limite', 'lento', 'sin_modelo', 'error_modelo', 'sin_imagen'])
    let ultimo = new ErrorHttp(502, 'error_modelo', 'La IA no pudo procesar la foto. Intenta con otra.')
    const inicio = Date.now()
    const intentos: { modelo: string; correr: (espera: number) => Promise<{ imagen: string; mime: string }> }[] = []
    for (const p of PROVEEDORES) {
      if (p === 'cloudflare' && typeof pequena === 'string') intentos.push({ modelo: CF_MODELO, correr: (e) => pedirCloudflare(e, pequena as string, mimePequena) })
      if (p === 'gemini') for (const m of MODELOS) intentos.push({ modelo: m, correr: (e) => pedir(m, e, imagen as string, mime) })
    }
    if (!intentos.length) throw new ErrorHttp(400, 'sin_imagen', 'Falta la foto pequeña: actualiza la app.')
    for (const { modelo, correr } of intentos) {
      const queda = PRESUPUESTO - (Date.now() - inicio)
      if (queda < 15_000) break
      try {
        const r = await correr(Math.min(90_000, queda))
        return responder({ ...r, modelo })
      } catch (e) {
        if (!(e instanceof ErrorHttp) || !reintentables.has(e.codigo)) throw e
        ultimo = e
      }
    }
    throw ultimo
  } catch (e) {
    if (e instanceof ErrorHttp) return responder({ error: e.message, codigo: e.codigo }, e.estado)
    console.error(e)
    return responder({ error: 'Algo falló al planchar la foto. Intenta de nuevo.', codigo: 'interno' }, 500)
  }
})
