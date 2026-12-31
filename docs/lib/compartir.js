// Compartir una pinta (Fase 15), como CompartirPinta y BotonCompartir en la app: la imagen de "Ver cómo se ve"
// si existe; si no, el collage de las fotos. Abajo, el nombre de la pinta y una marca pequeña "Armario IA"
// (sin correo ni apodo de la persona). En el celular abre el menú de compartir (WhatsApp, Instagram…);
// donde el navegador no deja compartir archivos, descarga la imagen.
import { collage } from './vista.js'

export const TEXTO_COMPARTIR = '¿Qué opinas de esta pinta?'

async function imagenBase(prendas, urls, vistaUrl) {
  if (vistaUrl) {
    try { return await createImageBitmap(await (await fetch(vistaUrl)).blob()) } catch { /* se usa el collage */ }
  }
  return (await collage(prendas, urls)).lienzo
}

/** JPEG de 1000 px de ancho con el pie (conPie en RepositorioVista). */
export async function imagenParaCompartir({ prendas, urls, vistaUrl, titulo }) {
  const img = await imagenBase(prendas, urls, vistaUrl)
  const ancho = 1000, alto = Math.round((img.height * ancho) / img.width), pie = 110
  const lienzo = document.createElement('canvas'); lienzo.width = ancho; lienzo.height = alto + pie
  const ctx = lienzo.getContext('2d')
  ctx.fillStyle = '#F6F4ED'; ctx.fillRect(0, 0, ancho, alto + pie)
  ctx.drawImage(img, 0, 0, ancho, alto)
  img.close?.()
  let nombre = (titulo || '').trim() || 'Mi pinta'
  if (nombre.length > 38) nombre = nombre.slice(0, 37) + '…'
  ctx.textBaseline = 'alphabetic'
  ctx.fillStyle = '#292D26'; ctx.font = "bold 40px 'Noto Serif', Georgia, serif"; ctx.textAlign = 'left'
  ctx.fillText(nombre, 36, alto + pie / 2 + 14)
  ctx.fillStyle = '#5C6B4F'; ctx.font = "28px 'Plus Jakarta Sans', system-ui, sans-serif"; ctx.textAlign = 'right'
  ctx.fillText('Armario IA', ancho - 36, alto + pie / 2 + 10)
  return new Promise((ok, falla) => lienzo.toBlob((b) => (b ? ok(b) : falla(new Error('No pude preparar la imagen.'))), 'image/jpeg', 0.9))
}

export async function compartir(jpeg, titulo) {
  const archivo = new File([jpeg], `pinta-${Date.now()}.jpg`, { type: 'image/jpeg' })
  const texto = titulo?.trim() ? `${TEXTO_COMPARTIR} (${titulo.trim()})` : TEXTO_COMPARTIR
  if (navigator.canShare?.({ files: [archivo] })) {
    try { await navigator.share({ files: [archivo], text: texto, title: 'Compartir pinta' }) } catch (e) { if (e?.name !== 'AbortError') throw e }
    return
  }
  // Computador u otro navegador: se descarga la imagen para mandarla a mano.
  const a = Object.assign(document.createElement('a'), { href: URL.createObjectURL(archivo), download: archivo.name })
  document.body.append(a); a.click(); a.remove()
  setTimeout(() => URL.revokeObjectURL(a.href), 10_000)
}

/**
 * Botón "Compartir" de una pinta (en Hoy, Mis pintas, Armar y el día del Calendario).
 * vistaUrl puede ser una función (la imagen de IA puede generarse después). Devuelve { boton, error }.
 */
export function botonCompartir({ titulo, prendas, urls, vistaUrl = null }) {
  const boton = document.createElement('button')
  boton.type = 'button'; boton.className = 'secundario'; boton.textContent = 'Compartir'
  boton.disabled = !prendas.length
  const error = document.createElement('p'); error.className = 'msg error'; error.hidden = true
  let lista = null // imagen ya preparada: si el navegador pidió otro toque para compartir
  boton.addEventListener('click', async () => {
    boton.disabled = true; error.hidden = true
    let texto = 'Compartir'
    try {
      if (!lista) {
        boton.textContent = 'Preparando…'
        const vista = typeof vistaUrl === 'function' ? vistaUrl() : vistaUrl
        lista = await imagenParaCompartir({ prendas, urls, vistaUrl: vista, titulo })
      }
      await compartir(lista, titulo)
      lista = null
    } catch (e) {
      // Preparar la imagen tardó y el navegador ya no cuenta el toque: queda lista para el siguiente.
      if (e?.name === 'NotAllowedError' && lista) texto = 'Imagen lista · Compartir'
      else { lista = null; error.textContent = e?.message || 'No pude preparar la imagen.'; error.hidden = false }
    } finally {
      boton.disabled = false; boton.textContent = texto
    }
  })
  return { boton, error }
}
