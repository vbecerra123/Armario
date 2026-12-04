// Mejora con IA la foto de una prenda: quita el fondo y la deja como foto de tienda
// (fondo blanco, luz pareja, centrada), sin cambiar la prenda.
// Recibe { imagen: base64 JPEG/PNG/WebP } y devuelve { imagen: base64, mime }.
// No guarda nada en Storage: la app muestra el resultado y lo sube al guardar la prenda.
//
// Variables:
//   GEMINI_API_KEY   llave de Google AI Studio (si falta, usa LLM_API_KEY, la del asistente)
//   IMG_MODEL        modelo de imágenes (por defecto gemini-3.1-flash-image-preview)
//   MEJORAS_POR_DIA  tope por persona en 24 h (por defecto 15). El modelo de imágenes NO tiene cupo gratis.
import 'jsr:@supabase/functions-js/edge-runtime.d.ts'

const SUPABASE_URL = Deno.env.get('SUPABASE_URL')!
const LLAVE = Deno.env.get('GEMINI_API_KEY') ?? Deno.env.get('LLM_API_KEY')
const MODELO = Deno.env.get('IMG_MODEL') ?? 'gemini-3.1-flash-image-preview'
const POR_DIA = Number(Deno.env.get('MEJORAS_POR_DIA') ?? 15)
const MAX_BASE64 = 4_000_000 // ≈3 MB de imagen; la app manda ≈200–400 KB
const ESPERA_MODELO = 90_000
const TIPOS = new Set(['image/jpeg', 'image/png', 'image/webp'])

const INSTRUCCIONES = `Convert this photo into a clean e-commerce product photo of the clothing item or accessory.
- Remove everything that is not the garment: background, furniture, hanger, hands, person, mannequin, other objects.
- Place the garment alone, centered, front view, laid flat or as if on an invisible mannequin, filling about 80% of the frame.
- Pure white background (#FFFFFF) with a very soft, natural shadow under the garment.
- Even, soft studio lighting and a neutral white balance.
- Keep the garment EXACTLY as it is: the same colors and shades, pattern, print, texture, logos, text, buttons, seams and shape.
  Do not recolor, redesign, add or remove details. Smooth only strong wrinkles.
- If there are several garments, keep only the main one.
Return only the edited image.`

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

/** Cabeceras para hablar con Supabase como la persona (RLS la limita a sus filas). */
function comoPersona(token: string, apikey: string) {
  return { apikey, Authorization: `Bearer ${token}` }
}

async function validarSesion(token: string, apikey: string) {
  const r = await fetch(`${SUPABASE_URL}/auth/v1/user`, { headers: comoPersona(token, apikey) })
  if (!r.ok) throw new ErrorHttp(401, 'sin_sesion', 'Tu sesión venció. Vuelve a entrar.')
}

async function mejorasHoy(token: string, apikey: string): Promise<number> {
  const desde = new Date(Date.now() - 24 * 3600_000).toISOString()
  const r = await fetch(`${SUPABASE_URL}/rest/v1/mejoras_foto?select=id&creado=gte.${desde}&limit=1`, {
    headers: { ...comoPersona(token, apikey), Prefer: 'count=exact' },
  })
  if (!r.ok) throw new ErrorHttp(500, 'sin_tabla', 'Falta preparar la base de datos para mejorar fotos (migración mejoras_foto).')
  await r.body?.cancel()
  return Number(r.headers.get('content-range')?.split('/')[1] ?? 0)
}

async function registrarMejora(token: string, apikey: string) {
  const r = await fetch(`${SUPABASE_URL}/rest/v1/mejoras_foto`, {
    method: 'POST',
    headers: { ...comoPersona(token, apikey), 'Content-Type': 'application/json', Prefer: 'return=minimal' },
    body: '{}',
  })
  await r.body?.cancel()
}

async function pedirAlModelo(imagen: string, mime: string): Promise<{ imagen: string; mime: string }> {
  let r: Response
  try {
    r = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${MODELO}:generateContent`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-goog-api-key': LLAVE! },
      body: JSON.stringify({
        contents: [{ parts: [{ text: INSTRUCCIONES }, { inline_data: { mime_type: mime, data: imagen } }] }],
        generationConfig: { responseModalities: ['TEXT', 'IMAGE'], imageConfig: { aspectRatio: '3:4' } },
      }),
      signal: AbortSignal.timeout(ESPERA_MODELO),
    })
  } catch (e) {
    throw (e as Error).name === 'TimeoutError'
      ? new ErrorHttp(504, 'lento', 'La IA tardó demasiado. Intenta de nuevo.')
      : new ErrorHttp(502, 'sin_modelo', 'No pude conectarme con la IA. Intenta de nuevo.')
  }
  if (r.status === 429) throw new ErrorHttp(429, 'limite', 'La IA está ocupada o se acabó el saldo de la llave. Intenta más tarde.')
  if (!r.ok) {
    console.error('modelo', r.status, (await r.text()).slice(0, 500))
    throw new ErrorHttp(502, 'error_modelo', 'La IA no pudo procesar la foto. Intenta con otra.')
  }
  const datos = await r.json()
  const partes = datos?.candidates?.[0]?.content?.parts ?? []
  const parte = partes.find((p: { inlineData?: { data?: string } }) => p.inlineData?.data)
  if (!parte) {
    console.error('sin imagen', datos?.candidates?.[0]?.finishReason, JSON.stringify(datos?.promptFeedback ?? ''))
    throw new ErrorHttp(422, 'sin_imagen', 'La IA no devolvió una imagen. Prueba con una foto donde la prenda se vea completa.')
  }
  return { imagen: parte.inlineData.data, mime: parte.inlineData.mimeType ?? 'image/png' }
}

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: CORS })
  try {
    if (req.method !== 'POST') throw new ErrorHttp(405, 'metodo', 'Usa POST.')
    const token = req.headers.get('Authorization')?.replace(/^Bearer\s+/i, '')
    const apikey = req.headers.get('apikey') ?? Deno.env.get('SUPABASE_ANON_KEY') ?? ''
    if (!token) throw new ErrorHttp(401, 'sin_sesion', 'Inicia sesión para mejorar fotos.')
    if (!LLAVE) throw new ErrorHttp(503, 'sin_llave', 'La mejora con IA aún no está configurada (falta GEMINI_API_KEY).')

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

    await validarSesion(token, apikey)
    if (await mejorasHoy(token, apikey) >= POR_DIA) {
      throw new ErrorHttp(429, 'tope_diario', `Ya mejoraste ${POR_DIA} fotos con IA en las últimas 24 horas. Mañana puedes seguir.`)
    }

    const resultado = await pedirAlModelo(imagen, mime)
    await registrarMejora(token, apikey)
    return responder(resultado)
  } catch (e) {
    if (e instanceof ErrorHttp) return responder({ error: e.message, codigo: e.codigo }, e.estado)
    console.error(e)
    return responder({ error: 'Algo falló al mejorar la foto. Intenta de nuevo.', codigo: 'interno' }, 500)
  }
})
