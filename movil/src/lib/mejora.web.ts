// Ajuste automático local en el navegador (canvas). Misma lógica que mejora.ts.
import { calcularMatriz, ENFOQUE } from './ajuste-foto'

const LADO_MUESTRA = 256
const CALIDAD = 0.82

export async function mejorarLocal(uri: string): Promise<string> {
  try {
    const img = new Image()
    img.src = uri
    await img.decode()
    const blob = await mejorarImagen(img)
    return blob ? URL.createObjectURL(blob) : uri
  } catch (e) {
    console.warn('No se pudo mejorar la foto', e)
    return uri
  }
}

/** Aplica la matriz de color y un enfoque suave; devuelve un JPEG. */
export async function mejorarImagen(fuente: CanvasImageSource & { width: number; height: number }): Promise<Blob | null> {
  const w = fuente.width, h = fuente.height
  const escala = Math.min(1, LADO_MUESTRA / Math.max(w, h))
  const muestra = document.createElement('canvas')
  muestra.width = Math.max(1, Math.round(w * escala)); muestra.height = Math.max(1, Math.round(h * escala))
  const cm = muestra.getContext('2d', { willReadFrequently: true })!
  cm.drawImage(fuente, 0, 0, muestra.width, muestra.height)
  const m = calcularMatriz(cm.getImageData(0, 0, muestra.width, muestra.height).data)

  const lienzo = document.createElement('canvas')
  lienzo.width = w; lienzo.height = h
  const ctx = lienzo.getContext('2d', { willReadFrequently: true })!
  ctx.drawImage(fuente, 0, 0)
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
  return new Promise((ok) => lienzo.toBlob(ok, 'image/jpeg', CALIDAD))
}

/** Convolución 3×3 con ENFOQUE (forma de cruz: centro y 4 vecinos). */
function enfocar(d: Uint8ClampedArray, w: number, h: number) {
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
