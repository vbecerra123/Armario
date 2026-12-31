// "Ver cómo se ve": la IA junta las prendas de una pinta en una sola imagen (juntas, en maniquí o puesta).
// 1) arma en el navegador un collage con las fotos (máx. 500×500, lo que acepta el modelo),
// 2) lo manda a la función vestir-pinta, 3) sube el resultado a la carpeta de la persona
// (<usuario>/pintas/<outfit>.jpg) y lo deja en outfits.vista_path para no generarlo otra vez.
import { supabase } from '../app.js'
import { SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY } from '../config.js'
import { botonCompartir } from './compartir.js'

const BUCKET = 'prendas'
export const MODOS_VISTA = [['maniqui', 'En maniquí'], ['mujer', 'Puesta · mujer'], ['hombre', 'Puesta · hombre'], ['junta', 'Juntas']]
const ORDEN = { abrigo: 0, superior: 1, completo: 1, inferior: 2, calzado: 3, accesorio: 4 }
const LADO = 500
let modoPreferido = localStorage.getItem('armario-vista-modo') || 'maniqui'

/** Collage con las fotos en orden de lectura. Devuelve { lienzo, piezas } (piezas = lo que va al prompt). */
export async function collage(prendas, urls) {
  const orden = [...prendas].sort((a, b) => (ORDEN[a.grupo] ?? 9) - (ORDEN[b.grupo] ?? 9))
  const imagenes = await Promise.all(orden.map(async (p) => {
    const url = p.foto_path && urls[p.foto_path]
    if (!url) return null
    try { return await createImageBitmap(await (await fetch(url)).blob()) } catch { return null }
  }))
  const conFoto = orden.map((p, i) => ({ p, img: imagenes[i] })).filter((x) => x.img)
  if (!conFoto.length) throw new Error('Ninguna prenda de esta pinta tiene foto. Agrega fotos en tu armario.')

  const n = conFoto.length
  const cols = n <= 1 ? 1 : n <= 4 ? 2 : 3
  const filas = Math.ceil(n / cols)
  const lienzo = document.createElement('canvas'); lienzo.width = LADO; lienzo.height = LADO
  const ctx = lienzo.getContext('2d')
  ctx.fillStyle = '#ffffff'; ctx.fillRect(0, 0, LADO, LADO)
  const ancho = LADO / cols, alto = LADO / filas, margen = 6
  conFoto.forEach(({ img }, i) => {
    const x = (i % cols) * ancho, y = Math.floor(i / cols) * alto
    const escala = Math.min((ancho - margen * 2) / img.width, (alto - margen * 2) / img.height)
    const w = img.width * escala, h = img.height * escala
    ctx.drawImage(img, x + (ancho - w) / 2, y + (alto - h) / 2, w, h)
    img.close?.()
  })
  const piezas = [
    ...conFoto.map(({ p }) => ({ rol: p.grupo, nombre: p.nombre, colores: p.colores ?? [], en_collage: true })),
    ...orden.filter((p) => !conFoto.some((x) => x.p === p)).map((p) => ({ rol: p.grupo, nombre: p.nombre, colores: p.colores ?? [], en_collage: false })),
  ]
  return { lienzo, piezas }
}

async function armarCollage(prendas, urls) {
  const { lienzo, piezas } = await collage(prendas, urls)
  return { dataUrl: lienzo.toDataURL('image/jpeg', 0.88), piezas }
}

/** Genera la imagen, la guarda y devuelve { ruta, url } (url firmada por 1 hora). */
export async function generarVista({ outfitId, usuarioId, prendas, urls, modo }) {
  const { dataUrl, piezas } = await armarCollage(prendas, urls)
  const { data: { session } } = await supabase.auth.getSession()
  if (!session) throw new Error('Tu sesión venció. Vuelve a entrar.')
  const r = await fetch(`${SUPABASE_URL}/functions/v1/vestir-pinta`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', apikey: SUPABASE_PUBLISHABLE_KEY, Authorization: `Bearer ${session.access_token}` },
    body: JSON.stringify({ imagen: dataUrl, modo, piezas }),
    signal: AbortSignal.timeout(130_000),
  }).catch((e) => { throw new Error(e.name === 'TimeoutError' ? 'La IA tardó demasiado. Intenta de nuevo.' : 'No pude conectarme con la IA.') })
  const cuerpo = await r.json().catch(() => null)
  if (!r.ok || !cuerpo?.imagen) throw new Error(cuerpo?.error || 'La IA no pudo armar la imagen.')

  const bytes = Uint8Array.from(atob(cuerpo.imagen), (c) => c.charCodeAt(0))
  const ruta = `${usuarioId}/pintas/${outfitId}.jpg`
  const subida = await supabase.storage.from(BUCKET).upload(ruta, new Blob([bytes], { type: cuerpo.mime || 'image/jpeg' }), { upsert: true, contentType: cuerpo.mime || 'image/jpeg' })
  if (subida.error) throw subida.error
  const act = await supabase.from('outfits').update({ vista_path: ruta }).eq('id', outfitId)
  if (act.error) throw act.error
  const { data } = await supabase.storage.from(BUCKET).createSignedUrl(ruta, 3600)
  return { ruta, url: data?.signedUrl ? `${data.signedUrl}&v=${Date.now()}` : URL.createObjectURL(new Blob([bytes])) }
}

/**
 * Bloque "Ver cómo se ve" dentro de `caja`: la imagen (si ya existe), el modo y el botón.
 * opciones: { prendas, urls, usuarioId, vistaUrl?, asegurarOutfit: () => Promise<outfitId>, alGenerar?(ruta, url), titulo? }
 * Trae también el botón "Compartir" (Fase 15): la imagen de IA si existe; si no, el collage de las fotos.
 */
export function montarVista(caja, opciones) {
  caja.replaceChildren()
  caja.classList.add('vista')
  const { prendas } = opciones
  if (prendas.length < 2) return

  const figura = document.createElement('figure'); figura.className = 'vista-ia'
  const img = document.createElement('img'); img.alt = 'Cómo se ve la pinta (imagen hecha con IA)'
  const pie = document.createElement('figcaption'); pie.textContent = 'Imagen hecha con IA: es una aproximación.'
  figura.append(img, pie)
  figura.hidden = !opciones.vistaUrl
  if (opciones.vistaUrl) img.src = opciones.vistaUrl

  const modos = document.createElement('div'); modos.className = 'chips chips-mini'
  for (const [id, texto] of MODOS_VISTA) {
    const b = document.createElement('button'); b.type = 'button'; b.className = 'chip'; b.textContent = texto
    b.setAttribute('aria-pressed', String(id === modoPreferido))
    b.addEventListener('click', () => {
      modoPreferido = id; localStorage.setItem('armario-vista-modo', id)
      modos.querySelectorAll('.chip').forEach((c) => c.setAttribute('aria-pressed', String(c === b)))
    })
    modos.append(b)
  }
  const boton = document.createElement('button'); boton.type = 'button'; boton.className = 'secundario'
  boton.textContent = opciones.vistaUrl ? 'Generar otra vez' : 'Ver cómo se ve junta'
  const estado = document.createElement('p'); estado.className = 'ayuda'; estado.hidden = true

  boton.addEventListener('click', async () => {
    boton.disabled = true
    estado.hidden = false; estado.className = 'ayuda cargando'
    estado.textContent = 'La IA está juntando tu pinta… (unos 20 segundos)'
    try {
      const outfitId = await opciones.asegurarOutfit()
      const { ruta, url } = await generarVista({ outfitId, usuarioId: opciones.usuarioId, prendas, urls: opciones.urls, modo: modoPreferido })
      img.src = url; figura.hidden = false; vistaActual = url
      estado.hidden = true
      boton.textContent = 'Generar otra vez'
      opciones.alGenerar?.(ruta, url)
    } catch (e) {
      estado.className = 'msg error'; estado.textContent = e.message
    } finally { boton.disabled = false }
  })

  let vistaActual = opciones.vistaUrl ?? null
  const compartir = botonCompartir({ titulo: opciones.titulo ?? 'Mi pinta', prendas, urls: opciones.urls, vistaUrl: () => vistaActual })
  const fila = document.createElement('div'); fila.className = 'fila-botones'
  fila.append(boton, compartir.boton)
  caja.append(figura, modos, fila, estado, compartir.error)
}
