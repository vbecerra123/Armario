// "Planchar con IA": deja la prenda como recién planchada y bonita (sin arrugas, bien acomodada,
// fondo crema de catálogo) sin cambiar la prenda. Lo pide la persona con un botón; no guarda nada en Storage:
// la app muestra Antes/Después y sube la elegida al guardar.
// Recibe { imagen: base64 o data URL (JPEG/PNG/WebP) } y devuelve { imagen: base64, mime, modelo } o { error, codigo }.
//
// Secretos (npx supabase secrets set ...):
//   GEMINI_API_KEY   llave de Google AI Studio (si falta, usa LLM_API_KEY, la del asistente).
//                    Los modelos de imagen suelen NO tener cupo gratis: la llave necesita facturación activa.
//   IMG_MODEL        opcional; ids separados por coma que se prueban en orden si uno no existe o está ocupado
//                    (por defecto gemini-3.1-flash-image-preview,gemini-2.5-flash-image)
//   PLANCHADOS_POR_DIA  tope por persona en 24 h (por defecto 10), porque cada foto cuesta.
import 'jsr:@supabase/functions-js/edge-runtime.d.ts'

const SUPABASE_URL = Deno.env.get('SUPABASE_URL')!
const LLAVE = Deno.env.get('GEMINI_API_KEY') ?? Deno.env.get('LLM_API_KEY')
const MODELOS = (Deno.env.get('IMG_MODEL')?.trim() || 'gemini-3.1-flash-image-preview,gemini-2.5-flash-image')
  .split(',').map((m) => m.trim()).filter(Boolean)
const POR_DIA = Number(Deno.env.get('PLANCHADOS_POR_DIA') ?? 10)
const MAX_BASE64 = 4_000_000 // ≈3 MB de imagen; la app manda ≈200–400 KB
const PRESUPUESTO = 120_000 // la web espera 140 s
const TIPOS = new Set(['image/jpeg', 'image/png', 'image/webp'])

const INSTRUCCIONES = `Edit this photo into a beautiful, clean catalog photo of the same clothing item or accessory.
Make the garment look freshly ironed and neatly presented:
- Remove wrinkles, creases, crumples and fold marks; the fabric should look smooth, steamed and well cared for.
- Arrange it neatly and symmetrically, front view, as if on an invisible mannequin or laid perfectly flat:
  collar, sleeves, straps and hem straight and aligned, natural drape.
- Remove everything that is not the garment: background, hanger, hands, person, furniture, other objects.
- Solid warm off-white background (#F4F1EC) with a very soft, natural shadow; garment centered, filling about 80% of the frame.
- Soft, even studio lighting with a neutral white balance.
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

/** Cuántas veces planchó la persona en las últimas 24 h (RLS: solo ve las suyas). */
async function planchadosHoy(cab: Record<string, string>): Promise<number> {
  const desde = new Date(Date.now() - 24 * 3600_000).toISOString()
  const r = await fetch(`${SUPABASE_URL}/rest/v1/planchados_foto?select=id&creado=gte.${desde}&limit=1`, {
    headers: { ...cab, Prefer: 'count=exact' },
  })
  await r.body?.cancel()
  if (!r.ok) throw new ErrorHttp(500, 'sin_tabla', 'Falta preparar la base de datos para planchar fotos (migración planchados_foto).')
  return Number(r.headers.get('content-range')?.split('/')[1] ?? 0)
}

async function registrar(cab: Record<string, string>, modelo: string) {
  const r = await fetch(`${SUPABASE_URL}/rest/v1/planchados_foto`, {
    method: 'POST',
    headers: { ...cab, 'Content-Type': 'application/json', Prefer: 'return=minimal' },
    body: JSON.stringify({ modelo }),
  })
  await r.body?.cancel()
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
    if (!LLAVE) throw new ErrorHttp(503, 'sin_llave', 'Planchar con IA aún no está configurado (falta GEMINI_API_KEY).')

    const cuerpo = await req.json().catch(() => null)
    let imagen: unknown = cuerpo?.imagen
    let mime = typeof cuerpo?.mime === 'string' ? cuerpo.mime : 'image/jpeg'
    if (typeof imagen === 'string' && imagen.startsWith('data:')) {
      const m = /^data:([^;]+);base64,(.*)$/s.exec(imagen)
      if (m) { mime = m[1]; imagen = m[2] }
    }
    if (typeof imagen !== 'string' || !imagen) throw new ErrorHttp(400, 'sin_imagen', 'Falta la foto.')
    if (imagen.length > MAX_BASE64) throw new ErrorHttp(413, 'muy_grande', 'La foto es demasiado grande.')
    if (!TIPOS.has(mime)) throw new ErrorHttp(400, 'tipo', 'Usa una foto JPG, PNG o WebP.')

    const cab = { apikey, Authorization: `Bearer ${token}` }
    const usuario = await fetch(`${SUPABASE_URL}/auth/v1/user`, { headers: cab })
    await usuario.body?.cancel()
    if (!usuario.ok) throw new ErrorHttp(401, 'sin_sesion', 'Tu sesión venció. Vuelve a entrar.')
    if (await planchadosHoy(cab) >= POR_DIA) {
      throw new ErrorHttp(429, 'tope_diario', `Ya planchaste ${POR_DIA} fotos con IA en las últimas 24 horas. Mañana puedes seguir.`)
    }

    // modelos en orden: si uno no existe, está ocupado o falla, el siguiente (sin pasar del presupuesto)
    const reintentables = new Set(['modelo_invalido', 'limite', 'lento', 'sin_modelo', 'error_modelo', 'sin_imagen'])
    let ultimo = new ErrorHttp(502, 'error_modelo', 'La IA no pudo procesar la foto. Intenta con otra.')
    const inicio = Date.now()
    for (const modelo of MODELOS) {
      const queda = PRESUPUESTO - (Date.now() - inicio)
      if (queda < 15_000) break
      try {
        const r = await pedir(modelo, Math.min(90_000, queda), imagen, mime)
        await registrar(cab, modelo)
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
