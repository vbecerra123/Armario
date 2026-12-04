// Mejora de fotos de prendas en el navegador.
//  - mejorarLienzo: ajuste automático gratis (luz, color, enfoque suave) con la matriz de ajuste-foto.js.
//  - mejorarConIA: manda la foto a la función "mejorar-foto" (quita el fondo, foto de tienda).
// Igual que movil/src/lib/mejora.web.ts y fotos.ts.
import { calcularMatriz, ENFOQUE } from './ajuste-foto.js'
import { SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY } from '../config.js'

const LADO_MUESTRA = 256

/** Aplica el ajuste automático sobre el lienzo (lo modifica). */
export function mejorarLienzo(lienzo) {
  const w = lienzo.width, h = lienzo.height
  const escala = Math.min(1, LADO_MUESTRA / Math.max(w, h))
  const muestra = document.createElement('canvas')
  muestra.width = Math.max(1, Math.round(w * escala)); muestra.height = Math.max(1, Math.round(h * escala))
  const cm = muestra.getContext('2d', { willReadFrequently: true })
  cm.drawImage(lienzo, 0, 0, muestra.width, muestra.height)
  const m = calcularMatriz(cm.getImageData(0, 0, muestra.width, muestra.height).data)

  const ctx = lienzo.getContext('2d', { willReadFrequently: true })
  const datos = ctx.getImageData(0, 0, w, h)
  const d = datos.data
  const o0 = m[4] * 255, o1 = m[9] * 255, o2 = m[14] * 255
  for (let i = 0; i < d.length; i += 4) {
    const r = d[i], g = d[i + 1], b = d[i + 2]
    d[i] = m[0] * r + m[1] * g + m[2] * b + o0 // Uint8ClampedArray recorta a 0–255
    d[i + 1] = m[5] * r + m[6] * g + m[7] * b + o1
    d[i + 2] = m[10] * r + m[11] * g + m[12] * b + o2
  }
  enfocar(d, w, h)
  ctx.putImageData(datos, 0, 0)
}

/** Convolución 3×3 con ENFOQUE (forma de cruz: centro y 4 vecinos). */
function enfocar(d, w, h) {
  const copia = new Uint8ClampedArray(d)
  const centro = ENFOQUE[4], lado = ENFOQUE[1]
  for (let y = 1; y < h - 1; y++) {
    for (let x = 1; x < w - 1; x++) {
      const i = (y * w + x) * 4
      for (let c = 0; c < 3; c++) {
        const j = i + c
        d[j] = centro * copia[j] + lado * (copia[j - 4] + copia[j + 4] + copia[j - w * 4] + copia[j + w * 4])
      }
    }
  }
}

/** Manda la foto (Blob) a la IA y devuelve la imagen resultante como data URL. */
export async function mejorarConIA(blob, token) {
  const imagen = await new Promise((ok, falla) => {
    const lector = new FileReader()
    lector.onload = () => ok(String(lector.result))
    lector.onerror = falla
    lector.readAsDataURL(blob)
  })
  let r
  try {
    r = await fetch(`${SUPABASE_URL}/functions/v1/mejorar-foto`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', apikey: SUPABASE_PUBLISHABLE_KEY, Authorization: `Bearer ${token}` },
      body: JSON.stringify({ imagen }),
      signal: AbortSignal.timeout(120_000),
    })
  } catch (e) {
    throw new Error(e.name === 'TimeoutError' ? 'La IA tardó demasiado. Intenta de nuevo.' : 'No pude conectarme con la IA. Revisa tu internet e intenta de nuevo.')
  }
  const cuerpo = await r.json().catch(() => null)
  if (!r.ok || !cuerpo?.imagen) throw new Error(cuerpo?.error || 'No pude mejorar la foto con IA. Intenta de nuevo.')
  return `data:${cuerpo.mime ?? 'image/png'};base64,${cuerpo.imagen}`
}
