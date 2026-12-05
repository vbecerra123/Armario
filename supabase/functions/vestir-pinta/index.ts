// "Ver cómo se ve": junta las prendas de una pinta en una sola imagen con IA:
//   junta    las prendas acomodadas juntas (flat lay, vista desde arriba)
//   maniqui  puestas en un maniquí invisible (efecto "ghost mannequin")
//   mujer / hombre   puestas en una persona, de cuerpo entero y sin mostrar la cara
//
// Recibe { imagen: collage (base64 o data URL, máx. 500×500, JPEG/PNG/WebP), modo, piezas: [{ rol, nombre, colores, en_collage }] }
// La app arma el collage con las fotos de las prendas en orden de lectura; las que no tienen foto van solo descritas.
// Devuelve { imagen: base64, mime } o { error, codigo }. No guarda nada: la app sube la imagen a la carpeta de la persona.
//
// Usa Cloudflare Workers AI (FLUX.2 klein 4B, gratis 10.000 neuronas al día compartidas con "Planchar").
// Secretos: CLOUDFLARE_ACCOUNT_ID, CLOUDFLARE_API_TOKEN (los mismos de Planchar)
//           VISTAS_POR_DIA  tope por persona en 24 h (por defecto 15), contado en usos_ia tipo 'vestir'.
import 'jsr:@supabase/functions-js/edge-runtime.d.ts'

const SUPABASE_URL = Deno.env.get('SUPABASE_URL')!
const CF_CUENTA = Deno.env.get('CLOUDFLARE_ACCOUNT_ID')?.trim()
const CF_TOKEN = Deno.env.get('CLOUDFLARE_API_TOKEN')?.trim()
const CF_MODELO = '@cf/black-forest-labs/flux-2-klein-4b'
const POR_DIA = Number(Deno.env.get('VISTAS_POR_DIA') ?? 15)
const MAX_BASE64 = 1_500_000 // el collage pesa ≈60–150 KB
const TIPOS = new Set(['image/jpeg', 'image/png', 'image/webp'])
const ROLES: Record<string, string> = {
  superior: 'top', completo: 'dress or jumpsuit', inferior: 'bottoms', abrigo: 'outer layer (jacket/coat)',
  calzado: 'shoes', accesorio: 'accessory',
}
const COMUN = `Keep every garment IDENTICAL to the reference: same colors and shades, pattern, print, texture, material,
logos, text, buttons, zippers, pockets, length and proportions. Do not recolor, redesign, add or remove details.
Do not add any clothing item, accessory or bag that is not listed. Solid warm off-white background (#F4F1EC),
soft even studio lighting, neutral white balance, high-end fashion catalog style, sharp focus.`
const MODOS: Record<string, string> = {
  junta: `Create a neat top-down flat lay photo of this complete outfit, all items laid together on the background as if
styled for a fashion catalog: top/outer layer at the top, bottoms below it, shoes at the bottom, accessories beside them.
Garments freshly ironed, without wrinkles, neatly arranged, slightly overlapping like a real styled outfit.`,
  maniqui: `Create a "ghost mannequin" (invisible mannequin) catalog photo of this complete outfit worn together as one look:
front view, full length from shoulders to shoes, the garments layered as they would be worn (outer layer open over the top,
top tucked or untucked naturally), hollow neck opening, no visible mannequin, no person, no skin.`,
  mujer: `Create a full-body fashion catalog photo of a woman wearing this complete outfit together as one look:
standing, front view, relaxed natural pose, the garments layered as they would be worn. Frame from the chin down to the shoes:
the face is NOT visible (cropped at the chin). Average build.`,
  hombre: `Create a full-body fashion catalog photo of a man wearing this complete outfit together as one look:
standing, front view, relaxed natural pose, the garments layered as they would be worn. Frame from the chin down to the shoes:
the face is NOT visible (cropped at the chin). Average build.`,
}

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

/** Texto que viene del navegador: una línea, sin caracteres raros y corto (va dentro del prompt). */
const limpio = (t: unknown, max: number) => (typeof t === 'string' ? t : '').replace(/[^\p{L}\p{N} ,.\-/()+&']/gu, ' ').replace(/\s+/g, ' ').trim().slice(0, max)

async function reservarUso(cab: Record<string, string>): Promise<number> {
  const r = await fetch(`${SUPABASE_URL}/rest/v1/rpc/reservar_uso_ia`, {
    method: 'POST', headers: { ...cab, 'Content-Type': 'application/json' },
    body: JSON.stringify({ p_tipo: 'vestir', p_limite: POR_DIA }),
  })
  if (r.status === 401 || r.status === 403) { await r.body?.cancel(); throw new ErrorHttp(401, 'sin_sesion', 'Tu sesión venció. Vuelve a entrar.') }
  if (!r.ok) {
    console.log('reservar_uso_ia', r.status, (await r.text()).slice(0, 200))
    throw new ErrorHttp(500, 'sin_tabla', 'Falta preparar la base de datos (migración vista_pintas).')
  }
  return Number(await r.json())
}

async function generar(prompt: string, imagen: string, mime: string) {
  if (!/^[0-9a-f]{32}$/i.test(CF_CUENTA ?? '')) throw new ErrorHttp(500, 'cuenta_invalida', 'CLOUDFLARE_ACCOUNT_ID no es válido.')
  const inicio = Date.now()
  const form = new FormData()
  form.append('prompt', prompt)
  form.append('input_image_0', new Blob([Uint8Array.from(atob(imagen), (c) => c.charCodeAt(0))], { type: mime }), 'collage')
  form.append('width', '768')
  form.append('height', '1024')
  let r: Response
  try {
    r = await fetch(`https://api.cloudflare.com/client/v4/accounts/${CF_CUENTA}/ai/run/${CF_MODELO}`, {
      method: 'POST', headers: { Authorization: `Bearer ${CF_TOKEN}` }, body: form, signal: AbortSignal.timeout(100_000),
    })
  } catch (e) {
    console.log('modelo', JSON.stringify({ ms: Date.now() - inicio, error: (e as Error).name }))
    throw (e as Error).name === 'TimeoutError'
      ? new ErrorHttp(504, 'lento', 'La IA tardó demasiado. Intenta de nuevo.')
      : new ErrorHttp(502, 'sin_modelo', 'No pude conectarme con la IA. Intenta de nuevo.')
  }
  const tipo = r.headers.get('content-type') ?? ''
  if (r.ok && tipo.startsWith('image/')) {
    const bytes = new Uint8Array(await r.arrayBuffer())
    let bin = ''
    for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode(...bytes.subarray(i, i + 0x8000))
    console.log('modelo', JSON.stringify({ ms: Date.now() - inicio, estado: r.status }))
    return { imagen: btoa(bin), mime: tipo.split(';')[0] }
  }
  const texto = await r.text()
  console.log('modelo', JSON.stringify({ ms: Date.now() - inicio, estado: r.status, ...(r.ok ? {} : { error: texto.slice(0, 400) }) }))
  if (r.status === 429 || (!r.ok && /neuron|daily|quota|limit/i.test(texto))) {
    throw new ErrorHttp(429, 'limite', 'Se acabó el cupo gratis de imágenes de hoy. Mañana se renueva.')
  }
  if (r.status === 401 || r.status === 403) throw new ErrorHttp(500, 'llave_invalida', 'El token de Cloudflare no es válido o no tiene permiso de Workers AI.')
  if (!r.ok) throw new ErrorHttp(502, 'error_modelo', 'La IA no pudo armar la imagen. Intenta de nuevo.')
  const salida = JSON.parse(texto)?.result?.image
  if (typeof salida !== 'string' || !salida) throw new ErrorHttp(422, 'sin_imagen', 'La IA no devolvió una imagen. Intenta de nuevo.')
  const crudo = salida.replace(/^data:[^;]+;base64,/, '')
  return { imagen: crudo, mime: crudo.startsWith('iVBOR') ? 'image/png' : 'image/jpeg' }
}

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: CORS })
  try {
    if (req.method !== 'POST') throw new ErrorHttp(405, 'metodo', 'Usa POST.')
    const token = req.headers.get('Authorization')?.replace(/^Bearer\s+/i, '')
    const apikey = req.headers.get('apikey') ?? Deno.env.get('SUPABASE_ANON_KEY') ?? ''
    if (!token) throw new ErrorHttp(401, 'sin_sesion', 'Inicia sesión para usar la IA.')
    if (!CF_CUENTA || !CF_TOKEN) throw new ErrorHttp(503, 'sin_llave', 'Falta configurar Cloudflare (los mismos secretos de Planchar).')

    const cuerpo = await req.json().catch(() => null)
    const modo = typeof cuerpo?.modo === 'string' && MODOS[cuerpo.modo] ? cuerpo.modo : null
    if (!modo) throw new ErrorHttp(400, 'modo', 'Modo no válido.')
    let imagen: unknown = cuerpo?.imagen
    let mime = 'image/jpeg'
    if (typeof imagen === 'string' && imagen.startsWith('data:')) {
      const m = /^data:([^;]+);base64,(.*)$/s.exec(imagen)
      if (m) { mime = m[1]; imagen = m[2] }
    }
    if (typeof imagen !== 'string' || !imagen) throw new ErrorHttp(400, 'sin_imagen', 'Faltan las fotos de las prendas.')
    if (imagen.length > MAX_BASE64) throw new ErrorHttp(413, 'muy_grande', 'Las fotos son demasiado grandes.')
    if (!TIPOS.has(mime)) throw new ErrorHttp(400, 'tipo', 'Formato de imagen no válido.')
    const piezas = (Array.isArray(cuerpo?.piezas) ? cuerpo.piezas : []).slice(0, 8).map((p: Record<string, unknown>) => ({
      rol: ROLES[String(p?.rol)] ?? 'item',
      nombre: limpio(p?.nombre, 60),
      colores: (Array.isArray(p?.colores) ? p.colores : []).slice(0, 3).map((c: unknown) => limpio(c, 20)).filter(Boolean),
      enCollage: p?.en_collage !== false,
    }))
    if (piezas.length < 2) throw new ErrorHttp(400, 'pocas', 'La pinta necesita al menos 2 prendas.')

    const cab = { apikey, Authorization: `Bearer ${token}` }
    const usuario = await fetch(`${SUPABASE_URL}/auth/v1/user`, { headers: cab })
    await usuario.body?.cancel()
    if (!usuario.ok) throw new ErrorHttp(401, 'sin_sesion', 'Tu sesión venció. Vuelve a entrar.')
    if (await reservarUso(cab) < 0) {
      throw new ErrorHttp(429, 'tope_diario', `Ya generaste ${POR_DIA} imágenes de pintas en las últimas 24 horas. Mañana puedes seguir.`)
    }

    const describir = (p: typeof piezas[number]) => `${p.rol}: "${p.nombre}"${p.colores.length ? ` (${p.colores.join(', ')})` : ''}`
    const enFoto = piezas.filter((p: typeof piezas[number]) => p.enCollage)
    const sinFoto = piezas.filter((p: typeof piezas[number]) => !p.enCollage)
    const prompt = [
      MODOS[modo],
      `Image 0 is a reference collage with one photo per item, in reading order (left to right, top to bottom):`,
      ...enFoto.map((p: typeof piezas[number], i: number) => `${i + 1}) ${describir(p)}`),
      sinFoto.length ? `Also include these items (no photo, follow the description): ${sinFoto.map(describir).join('; ')}.` : '',
      `The outfit has exactly these ${piezas.length} items. Ignore the collage layout, borders and background: use only the items.`,
      COMUN,
      'Return only the image.',
    ].filter(Boolean).join('\n')

    return responder(await generar(prompt, imagen, mime))
  } catch (e) {
    if (e instanceof ErrorHttp) return responder({ error: e.message, codigo: e.codigo }, e.estado)
    console.error(e)
    return responder({ error: 'Algo falló al armar la imagen. Intenta de nuevo.', codigo: 'interno' }, 500)
  }
})
